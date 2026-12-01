package com.cafe.beanorder.notification.sse;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import com.cafe.beanorder.admin.token.AdminTokenStore;
import com.cafe.beanorder.product.entity.Origin;
import com.cafe.beanorder.product.entity.Product;
import com.cafe.beanorder.product.repository.ProductRepository;
import com.cafe.beanorder.support.MutableTestClock;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 관리자 SSE 실제 서버 테스트 (내장 Tomcat + 실제 Spring Security 필터 + 실제 비동기 응답).
 * 주문은 실제 POST /api/orders 로 만들고, 커밋 후 SSE 로 받는지 확인한다.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"spring.datasource.url=jdbc:h2:mem:sse-server-test;DB_CLOSE_DELAY=-1",
		"app.notification.sse.max-connections=5" })
@ExtendWith(OutputCaptureExtension.class)
class AdminNotificationSseServerTest {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime START = LocalDateTime.of(2026, 11, 30, 10, 0);
	private static final String STREAM_PATH = "/api/admin/notifications/stream";
	private static final String CUSTOMER_EMAIL = "sse-customer@example.com";
	private static final String CUSTOMER_ADDRESS = "부산시 해운대구 센텀로 1";

	@TestConfiguration
	static class FixedClockConfig {

		@Bean
		@Primary
		MutableTestClock mutableTestClock() {
			return new MutableTestClock(START.atZone(SEOUL).toInstant(), SEOUL);
		}

	}

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private AdminNotificationSseService sseService;

	@Autowired
	private AdminTokenStore adminTokenStore;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private MutableTestClock clock;

	@Autowired
	private JsonMapper jsonMapper;

	private final HttpClient httpClient = HttpClient.newHttpClient();
	private final List<SseTestClient> openClients = new ArrayList<>();
	private Long productId;

	@BeforeEach
	void set_up() {
		clock.set_instant(START.atZone(SEOUL).toInstant());
		productId = productRepository.save(Product.create("Ethiopia Sidamo", 7000, null, Origin.ETHIOPIA, null)).getId();
	}

	@AfterEach
	void tear_down() {
		openClients.forEach(SseTestClient::close);
		sseService.close_all(); // 테스트 사이에 연결이 남아 상한에 걸리지 않도록
	}

	@Test
	void close_all_ends_streams_cleanly() throws Exception {
		SseTestClient client = open("Bearer " + adminTokenStore.issue_token());
		assertThat(client.next(Duration.ofSeconds(5))).containsEntry("event", "ready");

		sseService.close_all();

		assertThat(client.await_end(Duration.ofSeconds(5))).isTrue();
		assertThat(sseService.connection_count()).isZero();
	}

	// ===== 인증 =====

	@Test
	void stream_requires_valid_bearer_token() throws Exception {
		for (String authorization : new String[] { null, "Bearer not-issued-token", "Basic abc" }) {
			SseTestClient client = open(authorization);
			assertThat(client.response.statusCode()).isEqualTo(401);
			assertThat(client.body_text()).contains("\"code\":\"UNAUTHORIZED\"");
		}
		// 쿼리 파라미터 토큰은 받지 않는다
		String token = adminTokenStore.issue_token();
		HttpResponse<String> queryToken = httpClient.send(HttpRequest.newBuilder(uri(STREAM_PATH + "?token=" + token))
			.header("Accept", "text/event-stream").GET().build(), HttpResponse.BodyHandlers.ofString());
		assertThat(queryToken.statusCode()).isEqualTo(401);
	}

	// ===== 연결·이벤트 =====

	@Test
	void valid_token_receives_ready_order_and_heartbeat_events() throws Exception {
		SseTestClient client = open("Bearer " + adminTokenStore.issue_token());

		assertThat(client.response.statusCode()).isEqualTo(200);
		assertThat(client.response.headers().firstValue("Content-Type")).hasValueSatisfying(
				value -> assertThat(value).startsWith("text/event-stream"));
		assertThat(client.response.headers().firstValue("X-Accel-Buffering")).hasValue("no");
		assertThat(client.response.headers().firstValue("Cache-Control")).hasValueSatisfying(
				value -> assertThat(value).contains("no-cache").contains("no-transform"));
		assertThat(client.response.headers().allValues("Set-Cookie")).isEmpty();

		Map<String, String> ready = client.next(Duration.ofSeconds(5));
		assertThat(ready).containsEntry("event", "ready");

		HttpResponse<String> orderResponse = post_order(2);
		assertThat(orderResponse.statusCode()).isEqualTo(201);
		long orderId = jsonMapper.readTree(orderResponse.body()).get("orderId").asLong();

		Map<String, String> accepted = client.next_named("order-accepted", Duration.ofSeconds(5));
		assertThat(accepted).isNotNull();
		JsonNode data = jsonMapper.readTree(accepted.get("data"));
		assertThat(data.get("orderId").asLong()).isEqualTo(orderId);
		assertThat(data.get("merged").asBoolean()).isFalse();
		assertThat(data.get("eventId").asString()).isEqualTo(accepted.get("id"));
		assertThat(data.get("addedQuantity").asInt()).isEqualTo(2);
		// 개인정보 없음
		assertThat(accepted.get("data")).doesNotContain(CUSTOMER_EMAIL).doesNotContain(CUSTOMER_ADDRESS)
			.doesNotContain("04524");

		sseService.send_heartbeats();
		assertThat(client.next_named("heartbeat", Duration.ofSeconds(5))).isNotNull();
	}

	@Test
	void merged_order_is_announced_as_merged() throws Exception {
		SseTestClient client = open("Bearer " + adminTokenStore.issue_token());
		assertThat(client.next(Duration.ofSeconds(5))).containsEntry("event", "ready");

		String email = "merge-" + System.nanoTime() + "@example.com";
		post_order(email, 1);
		Map<String, String> first = client.next_named("order-accepted", Duration.ofSeconds(5));
		post_order(email, 2);
		Map<String, String> second = client.next_named("order-accepted", Duration.ofSeconds(5));

		JsonNode firstData = jsonMapper.readTree(first.get("data"));
		JsonNode secondData = jsonMapper.readTree(second.get("data"));
		assertThat(secondData.get("merged").asBoolean()).isTrue();
		assertThat(secondData.get("orderId").asLong()).isEqualTo(firstData.get("orderId").asLong());
		assertThat(secondData.get("addedQuantity").asInt()).isEqualTo(2);
		assertThat(secondData.get("orderTotalQuantity").asInt()).isEqualTo(3);
	}

	@Test
	void every_admin_connection_receives_and_closed_one_does_not_break_others() throws Exception {
		SseTestClient first = open("Bearer " + adminTokenStore.issue_token());
		SseTestClient second = open("Bearer " + adminTokenStore.issue_token());
		assertThat(first.next(Duration.ofSeconds(5))).containsEntry("event", "ready");
		assertThat(second.next(Duration.ofSeconds(5))).containsEntry("event", "ready");

		post_order(1);
		assertThat(first.next_named("order-accepted", Duration.ofSeconds(5))).isNotNull();
		assertThat(second.next_named("order-accepted", Duration.ofSeconds(5))).isNotNull();

		first.close(); // 한 관리자 연결이 끊김
		for (int i = 0; i < 3; i++) {
			sseService.send_heartbeats(); // 끊긴 연결로 보내기 실패 → 그 연결만 정리
		}
		post_order(1);
		assertThat(second.next_named("order-accepted", Duration.ofSeconds(5))).isNotNull();
	}

	@Test
	void expired_token_closes_stream_with_auth_expired(CapturedOutput output) throws Exception {
		SseTestClient client = open("Bearer " + adminTokenStore.issue_token());
		assertThat(client.next(Duration.ofSeconds(5))).containsEntry("event", "ready");

		clock.advance(Duration.ofHours(1)); // 토큰 유효 시간 1시간 경과
		sseService.send_heartbeats();

		Map<String, String> expired = client.next_named("auth-expired", Duration.ofSeconds(5));
		assertThat(expired).isNotNull();
		assertThat(expired.get("data")).contains("UNAUTHORIZED");
		// 서버가 연결을 정상 종료한다 (비동기 dispatch 가 보안 필터에서 막히지 않음)
		assertThat(client.await_end(Duration.ofSeconds(5))).isTrue();
		assertThat(output.getAll()).doesNotContain("AccessDenied").doesNotContain("AuthorizationDenied")
			.doesNotContain("Unable to handle the Spring Security Exception");
	}

	@Test
	void rejects_connections_over_limit_with_503() throws Exception {
		int available = 5 - sseService.connection_count();
		for (int i = 0; i < available; i++) {
			SseTestClient client = open("Bearer " + adminTokenStore.issue_token());
			assertThat(client.next(Duration.ofSeconds(5))).containsEntry("event", "ready");
		}
		SseTestClient rejected = open("Bearer " + adminTokenStore.issue_token());
		assertThat(rejected.response.statusCode()).isEqualTo(503);
		assertThat(rejected.body_text()).contains("NOTIFICATION_CONNECTION_LIMIT");
	}

	@Test
	void stream_logs_do_not_contain_token_or_customer_data(CapturedOutput output) throws Exception {
		String token = adminTokenStore.issue_token();
		SseTestClient client = open("Bearer " + token);
		assertThat(client.next(Duration.ofSeconds(5))).containsEntry("event", "ready");
		post_order(1);
		assertThat(client.next_named("order-accepted", Duration.ofSeconds(5))).isNotNull();

		assertThat(output.getAll()).doesNotContain(token).doesNotContain(CUSTOMER_EMAIL)
			.doesNotContain(CUSTOMER_ADDRESS);
	}

	// ===== 도우미 =====

	private SseTestClient open(String authorization) throws Exception {
		SseTestClient client = SseTestClient.open(httpClient, uri(STREAM_PATH), authorization);
		openClients.add(client);
		return client;
	}

	private HttpResponse<String> post_order(int quantity) throws Exception {
		return post_order(CUSTOMER_EMAIL.replace("@", "-" + System.nanoTime() + "@"), quantity);
	}

	private HttpResponse<String> post_order(String email, int quantity) throws Exception {
		String body = jsonMapper.writeValueAsString(Map.of("email", email, "address", CUSTOMER_ADDRESS, "zipcode",
				"04524", "items", List.of(Map.of("productId", productId, "quantity", quantity))));
		return httpClient.send(HttpRequest.newBuilder(uri("/api/orders"))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
	}

	private URI uri(String path) {
		return URI.create("http://localhost:" + port + path);
	}

}
