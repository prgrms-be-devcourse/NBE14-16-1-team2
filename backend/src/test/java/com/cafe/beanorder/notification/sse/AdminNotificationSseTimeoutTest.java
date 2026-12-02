package com.cafe.beanorder.notification.sse;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import com.cafe.beanorder.admin.token.AdminTokenStore;

/**
 * SSE 연결 최대 유지 시간(timeout)이 지나면 서버가 연결을 정상 종료하고 목록에서 정리하는지.
 * 종료 때 생기는 비동기(ASYNC) dispatch 가 Spring Security 에서 401·403 으로 막히지 않는지도 함께 본다.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"spring.datasource.url=jdbc:h2:mem:sse-timeout-test;DB_CLOSE_DELAY=-1",
		"app.notification.sse.timeout=PT1S" })
@ExtendWith(OutputCaptureExtension.class)
class AdminNotificationSseTimeoutTest {

	@Value("${local.server.port}")
	private int port;

	@Autowired
	private AdminTokenStore adminTokenStore;

	@Autowired
	private AdminNotificationSseService sseService;

	@Test
	void server_closes_stream_after_timeout_and_cleans_up(CapturedOutput output) throws Exception {
		HttpClient httpClient = HttpClient.newHttpClient();
		try (SseTestClient client = SseTestClient.open(httpClient,
				URI.create("http://localhost:" + port + "/api/admin/notifications/stream"),
				"Bearer " + adminTokenStore.issue_token())) {
			assertThat(client.response.statusCode()).isEqualTo(200);
			assertThat(client.next(Duration.ofSeconds(5))).containsEntry("event", "ready");
			assertThat(sseService.connection_count()).isEqualTo(1);

			assertThat(client.await_end(Duration.ofSeconds(10))).isTrue();
		}
		assertThat(sseService.connection_count()).isZero();
		assertThat(output.getAll()).doesNotContain("AccessDenied").doesNotContain("AuthorizationDenied")
			.doesNotContain("Unable to handle the Spring Security Exception");
	}

}
