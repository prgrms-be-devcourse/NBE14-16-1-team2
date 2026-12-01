package com.cafe.beanorder.notification.sse;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.SmartLifecycle;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.cafe.beanorder.admin.token.AdminTokenStore;
import com.cafe.beanorder.global.error.BusinessException;
import com.cafe.beanorder.global.error.ErrorCode;
import com.cafe.beanorder.notification.NotificationConfig;
import com.cafe.beanorder.notification.NotificationProperties;
import com.cafe.beanorder.notification.OrderAcceptedEvent;

import lombok.extern.slf4j.Slf4j;

/**
 * 관리자 SSE 연결 관리와 이벤트 전송.
 *
 * <ul>
 *   <li>연결 수 상한(max-connections)을 넘으면 503 NOTIFICATION_CONNECTION_LIMIT 으로 거절한다.</li>
 *   <li>연결 직후 ready, 주기적으로 heartbeat, 주문 접수 시 order-accepted 이벤트를 보낸다.</li>
 *   <li>heartbeat·전송 때마다 연결에 쓴 관리자 토큰이 아직 유효한지 확인해, 만료됐으면 auth-expired 를 보내고 닫는다.</li>
 *   <li>연결별로 따로 보내고, 한 연결의 전송 실패는 그 연결만 정리한다. 다른 관리자 연결은 영향받지 않는다.</li>
 *   <li>완료·타임아웃·오류 콜백에서 연결 목록에서 제거한다.</li>
 *   <li>토큰 원문은 메모리에서 만료 확인에만 쓰고 로그에 남기지 않는다. 로그에는 연결 ID 앞부분만 쓴다.</li>
 *   <li>재접속 시 놓친 이벤트를 다시 보내지 않는다. (이벤트 보관 없음)</li>
 *   <li>서버 종료: SmartLifecycle 로 웹 서버의 graceful shutdown 보다 먼저 멈춘다. 열린 SSE 연결을 먼저 닫고
 *       새 연결은 503 NOTIFICATION_UNAVAILABLE 로 거절해, graceful shutdown 이 끝나지 않는 SSE 요청을
 *       기다리느라 종료가 30초(기본 대기 시간) 늦어지지 않게 한다.</li>
 * </ul>
 */
@Slf4j
@Service
public class AdminNotificationSseService implements SmartLifecycle {

	static final String READY_EVENT = "ready";
	static final String HEARTBEAT_EVENT = "heartbeat";
	static final String ORDER_ACCEPTED_EVENT = "order-accepted";
	static final String AUTH_EXPIRED_EVENT = "auth-expired";

	private record Connection(String connectionId, SseEmitter emitter, String token) {

		@Override
		public String toString() {
			return "Connection[" + connectionId + "]";
		}

	}

	private final Map<String, Connection> connections = new ConcurrentHashMap<>();
	private final NotificationProperties.Sse settings;
	private final AdminTokenStore adminTokenStore;
	private final Executor sseExecutor;
	// 서버 종료가 시작되면 true. 이후 새 연결을 받지 않는다. (connections 로 동기화)
	private boolean isStopping = false;
	private volatile boolean isRunning = false;

	public AdminNotificationSseService(NotificationProperties notificationProperties, AdminTokenStore adminTokenStore,
			@Qualifier(NotificationConfig.SSE_EXECUTOR) Executor sseExecutor) {
		this.settings = notificationProperties.sse();
		this.adminTokenStore = adminTokenStore;
		this.sseExecutor = sseExecutor;
	}

	/** 새 연결을 만들고 ready 이벤트를 보낸다. token 은 이미 보안 필터에서 검증된 관리자 토큰이다. */
	public SseEmitter connect(String token) {
		return register(new SseEmitter(settings.timeout().toMillis()), token);
	}

	/** 연결 등록 (테스트에서 전송 실패 emitter 를 넣을 수 있도록 분리) */
	SseEmitter register(SseEmitter emitter, String token) {
		Connection connection = new Connection(UUID.randomUUID().toString(), emitter, token);
		synchronized (connections) {
			if (isStopping) {
				throw new BusinessException(ErrorCode.NOTIFICATION_UNAVAILABLE);
			}
			if (connections.size() >= settings.maxConnections()) {
				throw new BusinessException(ErrorCode.NOTIFICATION_CONNECTION_LIMIT);
			}
			connections.put(connection.connectionId(), connection);
		}
		emitter.onCompletion(() -> remove(connection));
		emitter.onTimeout(() -> {
			remove(connection);
			emitter.complete();
		});
		emitter.onError(exception -> remove(connection));

		send(connection, SseEmitter.event()
			.name(READY_EVENT)
			.data(Map.of("heartbeatIntervalSeconds", settings.heartbeatInterval().toSeconds()),
					MediaType.APPLICATION_JSON));
		return emitter;
	}

	/** 주문 접수 이벤트를 모든 관리자 연결에 보낸다. (SSE 전용 실행기 스레드에서 호출) */
	public void broadcast_order_accepted(OrderAcceptedEvent event) {
		for (Connection connection : connections.values()) {
			if (close_if_token_expired(connection)) {
				continue;
			}
			send(connection, SseEmitter.event()
				.id(event.eventId())
				.name(ORDER_ACCEPTED_EVENT)
				.data(event, MediaType.APPLICATION_JSON));
		}
	}

	/** heartbeat 주기마다 전송 작업을 SSE 실행기에 넣는다. 스케줄러 스레드는 전송을 기다리지 않는다. */
	@Scheduled(fixedDelayString = "${app.notification.sse.heartbeat-interval}",
			initialDelayString = "${app.notification.sse.heartbeat-interval}")
	public void schedule_heartbeat() {
		if (connections.isEmpty()) {
			return;
		}
		try {
			sseExecutor.execute(this::send_heartbeats);
		}
		catch (RejectedExecutionException exception) {
			log.warn("SSE heartbeat 건너뜀: 알림 큐 포화");
		}
	}

	/** heartbeat 전송과 토큰 만료 연결 정리 */
	public void send_heartbeats() {
		for (Connection connection : connections.values()) {
			if (close_if_token_expired(connection)) {
				continue;
			}
			send(connection, SseEmitter.event().name(HEARTBEAT_EVENT).data("{}", MediaType.APPLICATION_JSON));
		}
	}

	public int connection_count() {
		return connections.size();
	}

	/**
	 * 모든 연결을 정상 종료한다. 서버 종료(stop) 때 호출돼 프론트가 끊김을 바로 알고 재접속을 시도하게 한다.
	 * (클라이언트가 먼저 끊은 연결은 다음 전송이 실패할 때 정리된다)
	 */
	public void close_all() {
		for (Connection connection : connections.values()) {
			remove(connection);
			try {
				connection.emitter().complete();
			}
			catch (RuntimeException exception) {
				// 이미 끊긴 연결
			}
		}
	}

	// ===== 서버 종료 순서 (SmartLifecycle) =====

	@Override
	public void start() {
		synchronized (connections) {
			isStopping = false;
		}
		isRunning = true;
	}

	/**
	 * 웹 서버 graceful shutdown 보다 먼저 호출된다. 새 연결을 막고 열린 연결을 모두 닫는다.
	 * 닫힌 SSE 요청은 바로 끝나므로 graceful shutdown 이 이 연결들을 기다리지 않는다.
	 */
	@Override
	public void stop() {
		synchronized (connections) {
			isStopping = true;
		}
		int openConnections = connections.size();
		close_all();
		isRunning = false;
		if (openConnections > 0) {
			log.info("서버 종료: 관리자 SSE 연결 {}개 종료", openConnections);
		}
	}

	@Override
	public boolean isRunning() {
		return isRunning;
	}

	/**
	 * 가장 늦게 시작하고 가장 먼저 멈추는 단계. Spring Boot 의 웹 서버 graceful shutdown 단계
	 * (SmartLifecycle.DEFAULT_PHASE - 1024) 보다 크므로 그보다 먼저 stop() 이 호출된다.
	 */
	@Override
	public int getPhase() {
		return SmartLifecycle.DEFAULT_PHASE;
	}

	private boolean close_if_token_expired(Connection connection) {
		if (adminTokenStore.is_valid(connection.token())) {
			return false;
		}
		remove(connection);
		try {
			connection.emitter().send(SseEmitter.event()
				.name(AUTH_EXPIRED_EVENT)
				.data(Map.of("code", ErrorCode.UNAUTHORIZED.name()), MediaType.APPLICATION_JSON));
			connection.emitter().complete();
		}
		catch (IOException | IllegalStateException exception) {
			// 이미 끊긴 연결: 목록에서 제거했으므로 추가 처리 없음
		}
		log.info("관리자 SSE 연결 종료: 토큰 만료 connection={}", short_id(connection));
		return true;
	}

	/** 한 연결에 보낸다. 실패하면 그 연결만 목록에서 제거하고 다른 연결은 계속 보낸다. */
	private void send(Connection connection, SseEmitter.SseEventBuilder event) {
		try {
			connection.emitter().send(event);
		}
		catch (IOException | IllegalStateException exception) {
			remove(connection);
			log.debug("관리자 SSE 전송 실패로 연결 정리 connection={} reason={}", short_id(connection),
					exception.getClass().getSimpleName());
		}
	}

	private void remove(Connection connection) {
		connections.remove(connection.connectionId(), connection);
	}

	private static String short_id(Connection connection) {
		return connection.connectionId().substring(0, 8);
	}

}
