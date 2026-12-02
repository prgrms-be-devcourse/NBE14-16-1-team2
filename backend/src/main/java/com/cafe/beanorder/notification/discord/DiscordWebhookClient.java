package com.cafe.beanorder.notification.discord;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.cafe.beanorder.notification.NotificationProperties;
import com.cafe.beanorder.notification.OrderAcceptedEvent;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * Discord Webhook 으로 주문 접수 메시지를 보낸다. (Java 기본 HttpClient 사용, 외부 라이브러리 없음)
 *
 * <ul>
 *   <li>메시지: 주문 번호·접수 시각·배송 예정일·병합 여부·이번 접수/누적 수량·금액만. 고객 이메일·주소·우편번호 없음</li>
 *   <li>allowed_mentions.parse = [] 로 @everyone·역할·사용자 멘션이 울리지 않게 한다.</li>
 *   <li>타임아웃: 연결(HttpClient)·응답(요청마다) 각각 설정. 리다이렉트는 따라가지 않는다.</li>
 *   <li>재시도: 최대 maxAttempts 회. 429 는 Retry-After 만큼(최대 maxRetryAfter) 기다리고,
 *       5xx·타임아웃·네트워크 오류는 retryBackoff 부터 2배씩 기다린다. 그 밖의 4xx 는 재시도하지 않는다.</li>
 *   <li>로그: 웹훅 주소·토큰·응답 본문·예외 메시지를 남기지 않고 eventId·orderId·결과 종류·상태 코드만 남긴다.
 *       응답 본문은 읽지 않고 버린다.</li>
 *   <li>이 클래스의 메서드는 Discord 전용 실행기 스레드에서만 호출된다. 대기(sleep)가 SSE·주문 요청을 막지 않는다.</li>
 * </ul>
 */
@Slf4j
public class DiscordWebhookClient {

	/** 테스트에서 실제로 기다리지 않도록 바꿀 수 있는 대기 함수 */
	@FunctionalInterface
	public interface Sleeper {

		void sleep(Duration duration) throws InterruptedException;

	}

	public static final Sleeper THREAD_SLEEPER = duration -> Thread.sleep(duration.toMillis());

	public enum Result {
		SUCCESS, DISABLED, CLIENT_ERROR, SERVER_ERROR, RATE_LIMITED, TIMEOUT, NETWORK_ERROR, INTERRUPTED
	}

	private static final DateTimeFormatter ACCEPTED_AT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

	private final HttpClient httpClient;
	private final URI webhookUri;
	private final NotificationProperties.Discord settings;
	private final JsonMapper jsonMapper;
	private final Sleeper sleeper;

	public DiscordWebhookClient(HttpClient httpClient, URI webhookUri, NotificationProperties.Discord settings,
			JsonMapper jsonMapper, Sleeper sleeper) {
		this.httpClient = httpClient;
		this.webhookUri = webhookUri;
		this.settings = settings;
		this.jsonMapper = jsonMapper;
		this.sleeper = sleeper;
	}

	/** DISCORD_WEBHOOK_URL 미설정 시 사용하는 비활성 클라이언트. 아무것도 보내지 않는다. */
	public static DiscordWebhookClient disabled() {
		return new DiscordWebhookClient(null, null, null, null, null);
	}

	public boolean is_enabled() {
		return webhookUri != null;
	}

	public Result send_order_accepted(OrderAcceptedEvent event) {
		if (!is_enabled()) {
			return Result.DISABLED;
		}
		HttpRequest request = HttpRequest.newBuilder(webhookUri)
			.timeout(settings.requestTimeout())
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(build_payload(event))))
			.build();

		int maxAttempts = settings.maxAttempts();
		Result lastResult = Result.NETWORK_ERROR;
		Integer lastStatus = null;
		for (int attempt = 1; attempt <= maxAttempts; attempt++) {
			Duration waitBeforeRetry;
			try {
				HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
				int status = response.statusCode();
				lastStatus = status;
				if (status >= 200 && status < 300) {
					log.info("Discord 알림 전송 eventId={} orderId={} attempts={}", event.eventId(), event.orderId(), attempt);
					return Result.SUCCESS;
				}
				if (status == 429) {
					lastResult = Result.RATE_LIMITED;
					waitBeforeRetry = retry_after_of(response);
					if (waitBeforeRetry.compareTo(settings.maxRetryAfter()) > 0) {
						break;
					}
				}
				else if (status >= 500) {
					lastResult = Result.SERVER_ERROR;
					waitBeforeRetry = backoff_for(attempt);
				}
				else {
					lastResult = Result.CLIENT_ERROR;
					break;
				}
			}
			catch (HttpTimeoutException exception) {
				lastResult = Result.TIMEOUT;
				lastStatus = null;
				waitBeforeRetry = backoff_for(attempt);
			}
			catch (IOException exception) {
				lastResult = Result.NETWORK_ERROR;
				lastStatus = null;
				waitBeforeRetry = backoff_for(attempt);
			}
			catch (InterruptedException exception) {
				Thread.currentThread().interrupt();
				lastResult = Result.INTERRUPTED;
				break;
			}

			if (attempt == maxAttempts) {
				break;
			}
			try {
				sleeper.sleep(waitBeforeRetry);
			}
			catch (InterruptedException exception) {
				Thread.currentThread().interrupt();
				lastResult = Result.INTERRUPTED;
				break;
			}
		}
		log.warn("Discord 알림 실패 eventId={} orderId={} result={} status={}", event.eventId(), event.orderId(),
				lastResult, lastStatus == null ? "-" : lastStatus);
		return lastResult;
	}

	/** Discord 로 보낼 JSON. 개인정보·토큰 없음, 멘션 비활성화 */
	Map<String, Object> build_payload(OrderAcceptedEvent event) {
		return Map.of("content", build_content(event), "allowed_mentions", Map.of("parse", List.of()));
	}

	static String build_content(OrderAcceptedEvent event) {
		StringBuilder content = new StringBuilder();
		if (event.merged()) {
			content.append("➕ 추가 주문이 접수되었습니다 (주문 #").append(event.orderId()).append("에 병합)\n");
		}
		else {
			content.append("☕ 새 주문이 접수되었습니다 (주문 #").append(event.orderId()).append(")\n");
		}
		content.append("접수 시각: ").append(event.acceptedAt().format(ACCEPTED_AT_FORMAT)).append('\n');
		content.append("배송 예정일: ").append(event.deliveryDate()).append('\n');
		content.append("이번 접수: ").append(event.addedQuantity()).append("개, ")
			.append(String.format("%,d", event.addedAmount())).append("원");
		if (event.merged()) {
			content.append("\n병합 후 누적: ").append(event.orderTotalQuantity()).append("개, ")
				.append(String.format("%,d", event.orderTotalAmount())).append("원");
		}
		return content.toString();
	}

	private Duration backoff_for(int attempt) {
		return settings.retryBackoff().multipliedBy(1L << Math.min(attempt - 1, 10));
	}

	/** 429 대기 시간: Retry-After(초, 소수 가능) → X-RateLimit-Reset-After → 기본 재시도 대기 순 */
	private Duration retry_after_of(HttpResponse<?> response) {
		return parse_seconds(response.headers().firstValue("Retry-After"))
			.or(() -> parse_seconds(response.headers().firstValue("X-RateLimit-Reset-After")))
			.orElse(settings.retryBackoff());
	}

	private static Optional<Duration> parse_seconds(Optional<String> headerValue) {
		try {
			return headerValue.map(String::trim)
				.map(Double::parseDouble)
				.filter(seconds -> seconds >= 0 && !seconds.isInfinite() && !seconds.isNaN())
				.map(seconds -> Duration.ofMillis((long) Math.ceil(seconds * 1000)));
		}
		catch (NumberFormatException exception) {
			return Optional.empty();
		}
	}

}
