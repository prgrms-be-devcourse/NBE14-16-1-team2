package com.cafe.beanorder.notification.discord;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.cafe.beanorder.notification.NotificationProperties;
import com.cafe.beanorder.notification.OrderAcceptedEvent;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Discord Webhook 클라이언트 테스트. 실제 Discord 대신 JDK 내장 HttpServer(로컬)로 응답을 흉내 낸다.
 * 재시도 대기는 실제로 기다리지 않고 기록만 하는 Sleeper 로 바꾼다.
 */
@ExtendWith(OutputCaptureExtension.class)
class DiscordWebhookClientTest {

	private static final String WEBHOOK_PATH = "/api/webhooks/123456/test-secret-webhook-token";

	/** 요청마다 꺼내 쓰는 응답 계획 */
	private record PlannedResponse(int status, String retryAfter, long delayMillis) {
	}

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final List<PlannedResponse> plan = Collections.synchronizedList(new ArrayList<>());
	private final ConcurrentLinkedQueue<String> receivedBodies = new ConcurrentLinkedQueue<>();
	private final AtomicInteger requestCount = new AtomicInteger();
	private final List<Duration> sleeps = new ArrayList<>();
	private HttpServer server;

	@BeforeEach
	void start_server() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", this::handle);
		server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
		server.start();
	}

	@AfterEach
	void stop_server() {
		server.stop(0);
	}

	private void handle(HttpExchange exchange) throws IOException {
		requestCount.incrementAndGet();
		receivedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
		PlannedResponse planned = plan.isEmpty() ? new PlannedResponse(204, null, 0) : plan.remove(0);
		if (planned.delayMillis() > 0) {
			try {
				Thread.sleep(planned.delayMillis());
			}
			catch (InterruptedException exception) {
				Thread.currentThread().interrupt();
			}
		}
		if (planned.retryAfter() != null) {
			exchange.getResponseHeaders().add("Retry-After", planned.retryAfter());
		}
		byte[] body = planned.status() == 204 ? new byte[0]
				: ("{\"message\":\"secret-error-detail\",\"retry_after\":1}").getBytes(StandardCharsets.UTF_8);
		exchange.sendResponseHeaders(planned.status(), planned.status() == 204 ? -1 : body.length);
		if (body.length > 0) {
			try (OutputStream outputStream = exchange.getResponseBody()) {
				outputStream.write(body);
			}
		}
		exchange.close();
	}

	@Test
	void sends_minimal_message_without_mentions_or_personal_data() {
		DiscordWebhookClient.Result result = client(3, Duration.ofSeconds(2)).send_order_accepted(event(true));

		assertThat(result).isEqualTo(DiscordWebhookClient.Result.SUCCESS);
		assertThat(requestCount.get()).isEqualTo(1);
		JsonNode payload = jsonMapper.readTree(receivedBodies.peek());
		assertThat(payload.get("allowed_mentions").get("parse").isArray()).isTrue();
		assertThat(payload.get("allowed_mentions").get("parse")).isEmpty();
		String content = payload.get("content").asString();
		assertThat(content).contains("추가 주문이 접수되었습니다").contains("주문 #42")
			.contains("접수 시각: 2026-11-30 14:03:12").contains("이번 접수: 2개, 12,000원")
			.contains("병합 후 누적: 5개, 31,000원");
		assertThat(content).doesNotContain("@").doesNotContain("example.com");
		assertThat(payload.size()).isEqualTo(2); // content, allowed_mentions 만
	}

	@Test
	void new_order_message_has_no_merged_total_line() {
		client(1, Duration.ofSeconds(2)).send_order_accepted(event(false));
		String content = jsonMapper.readTree(receivedBodies.peek()).get("content").asString();
		assertThat(content).contains("새 주문이 접수되었습니다 (주문 #42)").doesNotContain("병합 후 누적");
	}

	@Test
	void retries_server_error_with_backoff_then_succeeds() {
		plan.add(new PlannedResponse(500, null, 0));
		plan.add(new PlannedResponse(503, null, 0));
		plan.add(new PlannedResponse(204, null, 0));

		DiscordWebhookClient.Result result = client(3, Duration.ofSeconds(2)).send_order_accepted(event(false));

		assertThat(result).isEqualTo(DiscordWebhookClient.Result.SUCCESS);
		assertThat(requestCount.get()).isEqualTo(3);
		assertThat(sleeps).containsExactly(Duration.ofMillis(100), Duration.ofMillis(200));
	}

	@Test
	void gives_up_after_max_attempts_and_logs_minimal_info(CapturedOutput output) {
		for (int i = 0; i < 5; i++) {
			plan.add(new PlannedResponse(500, null, 0));
		}
		OrderAcceptedEvent event = event(false);

		DiscordWebhookClient.Result result = client(3, Duration.ofSeconds(2)).send_order_accepted(event);

		assertThat(result).isEqualTo(DiscordWebhookClient.Result.SERVER_ERROR);
		assertThat(requestCount.get()).isEqualTo(3);
		assertThat(output.getAll()).contains("Discord 알림 실패 eventId=" + event.eventId() + " orderId=42")
			.contains("result=SERVER_ERROR status=500")
			.doesNotContain("test-secret-webhook-token").doesNotContain("secret-error-detail")
			.doesNotContain("127.0.0.1");
	}

	@Test
	void waits_retry_after_on_429_then_succeeds() {
		plan.add(new PlannedResponse(429, "0.25", 0));
		plan.add(new PlannedResponse(204, null, 0));

		DiscordWebhookClient.Result result = client(3, Duration.ofSeconds(2)).send_order_accepted(event(false));

		assertThat(result).isEqualTo(DiscordWebhookClient.Result.SUCCESS);
		assertThat(sleeps).containsExactly(Duration.ofMillis(250));
	}

	@Test
	void stops_on_429_when_retry_after_exceeds_limit() {
		plan.add(new PlannedResponse(429, "60", 0));

		DiscordWebhookClient.Result result = client(3, Duration.ofSeconds(2)).send_order_accepted(event(false));

		assertThat(result).isEqualTo(DiscordWebhookClient.Result.RATE_LIMITED);
		assertThat(requestCount.get()).isEqualTo(1);
		assertThat(sleeps).isEmpty();
	}

	@Test
	void does_not_retry_client_error() {
		plan.add(new PlannedResponse(404, null, 0));

		DiscordWebhookClient.Result result = client(3, Duration.ofSeconds(2)).send_order_accepted(event(false));

		assertThat(result).isEqualTo(DiscordWebhookClient.Result.CLIENT_ERROR);
		assertThat(requestCount.get()).isEqualTo(1);
	}

	@Test
	void request_timeout_is_reported_and_retried_within_limit() {
		plan.add(new PlannedResponse(204, null, 1500));
		plan.add(new PlannedResponse(204, null, 1500));

		long started = System.nanoTime();
		DiscordWebhookClient.Result result = client(2, Duration.ofMillis(300)).send_order_accepted(event(false));
		long elapsedMillis = (System.nanoTime() - started) / 1_000_000;

		assertThat(result).isEqualTo(DiscordWebhookClient.Result.TIMEOUT);
		assertThat(requestCount.get()).isEqualTo(2);
		assertThat(elapsedMillis).isLessThan(2500); // 응답 1.5초를 기다리지 않고 0.3초씩만
	}

	@Test
	void connection_failure_is_network_error() throws IOException {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0)) {
			closedPort = socket.getLocalPort();
		}
		DiscordWebhookClient client = new DiscordWebhookClient(http_client(),
				URI.create("http://127.0.0.1:" + closedPort + WEBHOOK_PATH), settings(2, Duration.ofSeconds(1)),
				jsonMapper, sleeps::add);

		assertThat(client.send_order_accepted(event(false))).isEqualTo(DiscordWebhookClient.Result.NETWORK_ERROR);
	}

	@Test
	void disabled_client_sends_nothing() {
		DiscordWebhookClient disabled = DiscordWebhookClient.disabled();
		assertThat(disabled.is_enabled()).isFalse();
		assertThat(disabled.send_order_accepted(event(false))).isEqualTo(DiscordWebhookClient.Result.DISABLED);
		assertThat(requestCount.get()).isZero();
	}

	private DiscordWebhookClient client(int maxAttempts, Duration requestTimeout) {
		return new DiscordWebhookClient(http_client(),
				URI.create("http://127.0.0.1:" + server.getAddress().getPort() + WEBHOOK_PATH),
				settings(maxAttempts, requestTimeout), jsonMapper, sleeps::add);
	}

	private static HttpClient http_client() {
		return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).version(HttpClient.Version.HTTP_1_1).build();
	}

	private static NotificationProperties.Discord settings(int maxAttempts, Duration requestTimeout) {
		return new NotificationProperties.Discord("https://discord.com" + WEBHOOK_PATH, Duration.ofSeconds(1),
				requestTimeout, maxAttempts, Duration.ofMillis(100), Duration.ofSeconds(10));
	}

	private static OrderAcceptedEvent event(boolean merged) {
		return new OrderAcceptedEvent(UUID.randomUUID().toString(), 42L, LocalDateTime.of(2026, 11, 30, 14, 3, 12),
				merged, LocalDate.of(2026, 12, 1), 2, 12_000, merged ? 5 : 2, merged ? 31_000 : 12_000);
	}

}
