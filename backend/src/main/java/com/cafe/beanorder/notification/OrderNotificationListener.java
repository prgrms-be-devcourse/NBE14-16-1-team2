package com.cafe.beanorder.notification;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.cafe.beanorder.notification.discord.DiscordWebhookClient;
import com.cafe.beanorder.notification.sse.AdminNotificationSseService;

import lombok.extern.slf4j.Slf4j;

/**
 * 주문 접수 이벤트를 커밋 후에만 받아 알림 작업을 실행기 큐에 넣는다.
 *
 * <ul>
 *   <li>AFTER_COMMIT: 롤백된 주문은 알림이 가지 않는다. 트랜잭션 밖에서 발행된 이벤트도 처리하지 않는다.</li>
 *   <li>이 메서드는 요청 스레드에서 실행되므로 큐에 넣기만 하고 바로 돌아간다. 실제 전송은 실행기 스레드가 한다.</li>
 *   <li>AFTER_COMMIT 리스너의 예외는 이미 커밋된 요청을 실패 응답으로 바꿀 수 있으므로, 모든 예외를 여기서 잡는다.</li>
 * </ul>
 */
@Slf4j
@Component
public class OrderNotificationListener {

	private final AdminNotificationSseService adminNotificationSseService;
	private final DiscordWebhookClient discordWebhookClient;
	private final Executor sseExecutor;
	private final Executor discordExecutor;

	public OrderNotificationListener(AdminNotificationSseService adminNotificationSseService,
			DiscordWebhookClient discordWebhookClient,
			@Qualifier(NotificationConfig.SSE_EXECUTOR) Executor sseExecutor,
			@Qualifier(NotificationConfig.DISCORD_EXECUTOR) Executor discordExecutor) {
		this.adminNotificationSseService = adminNotificationSseService;
		this.discordWebhookClient = discordWebhookClient;
		this.sseExecutor = sseExecutor;
		this.discordExecutor = discordExecutor;
	}

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void on_order_accepted(OrderAcceptedEvent event) {
		submit(sseExecutor, "admin-sse", event, () -> adminNotificationSseService.broadcast_order_accepted(event));
		if (discordWebhookClient.is_enabled()) {
			submit(discordExecutor, "discord", event, () -> discordWebhookClient.send_order_accepted(event));
		}
	}

	private static void submit(Executor executor, String channel, OrderAcceptedEvent event, Runnable task) {
		try {
			executor.execute(() -> {
				try {
					task.run();
				}
				catch (RuntimeException exception) {
					log.warn("주문 알림 처리 실패 channel={} eventId={} orderId={} reason={}", channel, event.eventId(),
							event.orderId(), exception.getClass().getSimpleName());
				}
			});
		}
		catch (RejectedExecutionException exception) {
			log.warn("주문 알림 큐 포화로 건너뜀 channel={} eventId={} orderId={}", channel, event.eventId(),
					event.orderId());
		}
		catch (RuntimeException exception) {
			log.warn("주문 알림 등록 실패 channel={} eventId={} orderId={} reason={}", channel, event.eventId(),
					event.orderId(), exception.getClass().getSimpleName());
		}
	}

}
