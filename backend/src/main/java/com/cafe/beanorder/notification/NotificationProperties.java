package com.cafe.beanorder.notification;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 주문 알림 설정 (app.notification.*). 기본값은 application.properties 에 있다.
 * 0 이하·누락 값은 시작 시 거부한다. Discord 웹훅 주소는 로그에 나오지 않도록 toString 에서 가린다.
 */
@ConfigurationProperties(prefix = "app.notification")
public record NotificationProperties(Sse sse, Executor executor, Discord discord) {

	public NotificationProperties {
		require(sse != null && executor != null && discord != null, "app.notification 설정이 누락되었습니다.");
	}

	/**
	 * @param maxConnections    동시에 유지할 관리자 SSE 연결 최대 수
	 * @param timeout           SSE 연결 최대 유지 시간 (지나면 서버가 닫고, 프론트가 다시 연결)
	 * @param heartbeatInterval heartbeat 전송·토큰 만료 확인 주기
	 */
	public record Sse(Integer maxConnections, Duration timeout, Duration heartbeatInterval) {

		public Sse {
			require(maxConnections != null && maxConnections > 0, "app.notification.sse.max-connections 는 0보다 커야 합니다.");
			require_positive(timeout, "app.notification.sse.timeout");
			require_positive(heartbeatInterval, "app.notification.sse.heartbeat-interval");
		}

	}

	/**
	 * @param sseQueueCapacity     관리자 SSE 전송 작업 큐 용량
	 * @param discordQueueCapacity Discord 전송 작업 큐 용량
	 */
	public record Executor(Integer sseQueueCapacity, Integer discordQueueCapacity) {

		public Executor {
			require(sseQueueCapacity != null && sseQueueCapacity > 0,
					"app.notification.executor.sse-queue-capacity 는 0보다 커야 합니다.");
			require(discordQueueCapacity != null && discordQueueCapacity > 0,
					"app.notification.executor.discord-queue-capacity 는 0보다 커야 합니다.");
		}

	}

	/**
	 * @param webhookUrl     DISCORD_WEBHOOK_URL. 비어 있으면 Discord 알림만 끈다. (형식 검증은 DiscordWebhookUrl)
	 * @param connectTimeout 연결 타임아웃
	 * @param requestTimeout 응답 타임아웃 (요청 1회 기준)
	 * @param maxAttempts    최대 시도 횟수 (첫 시도 포함)
	 * @param retryBackoff   5xx·네트워크 오류 재시도 첫 대기 시간 (시도마다 2배)
	 * @param maxRetryAfter  429 Retry-After 로 기다릴 최대 시간. 넘으면 재시도하지 않음
	 */
	public record Discord(String webhookUrl, Duration connectTimeout, Duration requestTimeout, Integer maxAttempts,
			Duration retryBackoff, Duration maxRetryAfter) {

		public Discord {
			require_positive(connectTimeout, "app.notification.discord.connect-timeout");
			require_positive(requestTimeout, "app.notification.discord.request-timeout");
			require(maxAttempts != null && maxAttempts > 0, "app.notification.discord.max-attempts 는 0보다 커야 합니다.");
			require_positive(retryBackoff, "app.notification.discord.retry-backoff");
			require_positive(maxRetryAfter, "app.notification.discord.max-retry-after");
		}

		public boolean is_enabled() {
			return webhookUrl != null && !webhookUrl.isBlank();
		}

		@Override
		public String toString() {
			return "Discord[webhookUrl=" + (is_enabled() ? "[PROTECTED]" : "(미설정)") + ", connectTimeout="
					+ connectTimeout + ", requestTimeout=" + requestTimeout + ", maxAttempts=" + maxAttempts
					+ ", retryBackoff=" + retryBackoff + ", maxRetryAfter=" + maxRetryAfter + "]";
		}

	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException(message);
		}
	}

	private static void require_positive(Duration duration, String key) {
		require(duration != null && !duration.isZero() && !duration.isNegative(), key + " 는 0보다 커야 합니다.");
	}

}
