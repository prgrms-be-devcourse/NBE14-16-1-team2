package com.cafe.beanorder.notification.sse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.cafe.beanorder.admin.config.AdminAuthProperties;
import com.cafe.beanorder.admin.token.AdminTokenStore;
import com.cafe.beanorder.global.error.BusinessException;
import com.cafe.beanorder.global.error.ErrorCode;
import com.cafe.beanorder.notification.NotificationProperties;
import com.cafe.beanorder.notification.OrderAcceptedEvent;
import com.cafe.beanorder.support.MutableTestClock;

/**
 * SSE 연결 관리 단위 테스트. 실제 네트워크 대신 보낸 이벤트를 기록하는 emitter 를 쓴다.
 * (실제 HTTP 스트림·보안 필터는 AdminNotificationSseServerTest 에서 확인)
 */
class AdminNotificationSseServiceTest {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private MutableTestClock clock;
	private AdminTokenStore tokenStore;
	private AdminNotificationSseService service;

	/** 보낸 이벤트 이름을 기록하는 emitter. failSend 이면 전송 시 IOException */
	static class RecordingEmitter extends SseEmitter {

		final List<String> sentEventNames = new ArrayList<>();
		final boolean failSend;
		boolean completed;

		RecordingEmitter(boolean failSend) {
			this.failSend = failSend;
		}

		@Override
		public synchronized void send(SseEventBuilder builder) throws IOException {
			if (failSend) {
				throw new IOException("연결 끊김");
			}
			Set<ResponseBodyEmitter.DataWithMediaType> parts = builder.build();
			String text = parts.stream().map(part -> String.valueOf(part.getData())).reduce("", String::concat);
			for (String line : text.split("\n")) {
				if (line.startsWith("event:")) {
					sentEventNames.add(line.substring("event:".length()));
				}
			}
		}

		@Override
		public synchronized void complete() {
			completed = true;
		}

	}

	@BeforeEach
	void set_up() {
		clock = new MutableTestClock(Instant.parse("2026-11-30T01:00:00Z"), SEOUL);
		tokenStore = new AdminTokenStore(clock, new AdminAuthProperties("test-only", Duration.ofHours(1), 100));
		service = new AdminNotificationSseService(properties(3), tokenStore, Runnable::run);
	}

	@Test
	void sends_ready_on_connect_and_order_event_to_every_connection() {
		RecordingEmitter first = new RecordingEmitter(false);
		RecordingEmitter second = new RecordingEmitter(false);
		service.register(first, tokenStore.issue_token());
		service.register(second, tokenStore.issue_token());

		service.broadcast_order_accepted(event());

		assertThat(first.sentEventNames).containsExactly("ready", "order-accepted");
		assertThat(second.sentEventNames).containsExactly("ready", "order-accepted");
	}

	@Test
	void failed_connection_is_removed_without_affecting_others() {
		RecordingEmitter healthy = new RecordingEmitter(false);
		RecordingEmitter broken = new RecordingEmitter(true);
		service.register(healthy, tokenStore.issue_token());
		service.register(broken, tokenStore.issue_token()); // ready 전송부터 실패 → 바로 정리
		RecordingEmitter healthyTwo = new RecordingEmitter(false);
		service.register(healthyTwo, tokenStore.issue_token());

		service.broadcast_order_accepted(event());
		service.send_heartbeats();

		assertThat(service.connection_count()).isEqualTo(2);
		assertThat(healthy.sentEventNames).containsExactly("ready", "order-accepted", "heartbeat");
		assertThat(healthyTwo.sentEventNames).containsExactly("ready", "order-accepted", "heartbeat");
	}

	@Test
	void rejects_connections_over_limit() {
		for (int i = 0; i < 3; i++) {
			service.register(new RecordingEmitter(false), tokenStore.issue_token());
		}
		assertThatThrownBy(() -> service.register(new RecordingEmitter(false), tokenStore.issue_token()))
			.isInstanceOf(BusinessException.class)
			.extracting(exception -> ((BusinessException) exception).getErrorCode())
			.isEqualTo(ErrorCode.NOTIFICATION_CONNECTION_LIMIT);
	}

	@Test
	void expired_token_connection_gets_auth_expired_and_is_closed_on_heartbeat() {
		RecordingEmitter oldTokenConnection = new RecordingEmitter(false);
		service.register(oldTokenConnection, tokenStore.issue_token());
		clock.advance(Duration.ofMinutes(30));
		RecordingEmitter newTokenConnection = new RecordingEmitter(false);
		service.register(newTokenConnection, tokenStore.issue_token());

		clock.advance(Duration.ofMinutes(30)); // 첫 토큰만 만료
		service.send_heartbeats();
		service.broadcast_order_accepted(event());

		assertThat(oldTokenConnection.sentEventNames).containsExactly("ready", "auth-expired");
		assertThat(oldTokenConnection.completed).isTrue();
		assertThat(newTokenConnection.sentEventNames).containsExactly("ready", "heartbeat", "order-accepted");
		assertThat(service.connection_count()).isEqualTo(1);
	}

	@Test
	void stop_closes_open_connections_and_rejects_new_ones() {
		RecordingEmitter open = new RecordingEmitter(false);
		service.start();
		service.register(open, tokenStore.issue_token());
		assertThat(service.isRunning()).isTrue();

		service.stop();

		assertThat(open.completed).isTrue();
		assertThat(service.connection_count()).isZero();
		assertThat(service.isRunning()).isFalse();
		assertThatThrownBy(() -> service.register(new RecordingEmitter(false), tokenStore.issue_token()))
			.isInstanceOf(BusinessException.class)
			.extracting(exception -> ((BusinessException) exception).getErrorCode())
			.isEqualTo(ErrorCode.NOTIFICATION_UNAVAILABLE);
	}

	@Test
	void stops_before_web_server_graceful_shutdown_phase() {
		// Spring Boot 웹 서버 graceful shutdown 단계: SmartLifecycle.DEFAULT_PHASE - 1024 (값이 클수록 먼저 멈춤)
		assertThat(service.getPhase()).isGreaterThan(org.springframework.context.SmartLifecycle.DEFAULT_PHASE - 1024);
	}

	@Test
	void heartbeat_schedule_skips_when_no_connection() {
		List<Runnable> submitted = new ArrayList<>();
		AdminNotificationSseService serviceWithQueue = new AdminNotificationSseService(properties(3), tokenStore,
				submitted::add);
		serviceWithQueue.schedule_heartbeat();
		assertThat(submitted).isEmpty();

		serviceWithQueue.register(new RecordingEmitter(false), tokenStore.issue_token());
		serviceWithQueue.schedule_heartbeat();
		assertThat(submitted).hasSize(1);
	}

	@Test
	void full_heartbeat_queue_does_not_throw() {
		AdminNotificationSseService rejecting = new AdminNotificationSseService(properties(3), tokenStore, task -> {
			throw new java.util.concurrent.RejectedExecutionException("full");
		});
		rejecting.register(new RecordingEmitter(false), tokenStore.issue_token());
		rejecting.schedule_heartbeat();
		assertThat(rejecting.connection_count()).isEqualTo(1);
	}

	private static NotificationProperties properties(int maxConnections) {
		return new NotificationProperties(
				new NotificationProperties.Sse(maxConnections, Duration.ofMinutes(30), Duration.ofSeconds(15)),
				new NotificationProperties.Executor(10, 10),
				new NotificationProperties.Discord("", Duration.ofSeconds(1), Duration.ofSeconds(1), 1,
						Duration.ofSeconds(1), Duration.ofSeconds(1)));
	}

	private static OrderAcceptedEvent event() {
		return new OrderAcceptedEvent(UUID.randomUUID().toString(), 1L, LocalDateTime.of(2026, 11, 30, 10, 0), false,
				LocalDate.of(2026, 11, 30), 1, 5000, 1, 5000);
	}

}
