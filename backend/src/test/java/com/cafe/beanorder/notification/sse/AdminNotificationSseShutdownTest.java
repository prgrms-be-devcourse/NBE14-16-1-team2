package com.cafe.beanorder.notification.sse;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

import com.cafe.beanorder.BeanOrderApplication;
import com.cafe.beanorder.admin.token.AdminTokenStore;

/**
 * 관리자 SSE 연결이 열려 있어도 서버 종료(graceful shutdown)가 기본 대기 시간(30초)까지 늘어지지 않는지.
 * 실제 서버를 띄우고, 스트림을 연 상태에서 컨텍스트를 닫아 걸린 시간을 잰다.
 */
class AdminNotificationSseShutdownTest {

	@Test
	void open_sse_stream_does_not_delay_graceful_shutdown() throws Exception {
		ConfigurableApplicationContext context = new SpringApplicationBuilder(BeanOrderApplication.class)
			.profiles("test")
			.run("--server.port=0", "--server.shutdown=graceful", "--spring.lifecycle.timeout-per-shutdown-phase=30s",
					"--spring.datasource.url=jdbc:h2:mem:sse-shutdown-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
		int port = ((WebServerApplicationContext) context).getWebServer().getPort();
		String token = context.getBean(AdminTokenStore.class).issue_token();

		try (SseTestClient client = SseTestClient.open(HttpClient.newHttpClient(),
				URI.create("http://localhost:" + port + "/api/admin/notifications/stream"), "Bearer " + token)) {
			assertThat(client.next(Duration.ofSeconds(5))).containsEntry("event", "ready");

			long started = System.nanoTime();
			CompletableFuture<Void> closing = CompletableFuture.runAsync(context::close);
			closing.get(60, TimeUnit.SECONDS);
			long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

			// 수정 전에는 열린 SSE 요청을 30초 동안 기다린 뒤에야 종료됐다
			assertThat(elapsedMillis).isLessThan(10_000);
			assertThat(client.await_end(Duration.ofSeconds(5))).isTrue();
		}
		finally {
			if (context.isActive()) {
				context.close();
			}
		}
	}

}
