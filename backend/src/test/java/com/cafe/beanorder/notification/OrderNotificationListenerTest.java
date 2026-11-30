package com.cafe.beanorder.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import com.cafe.beanorder.notification.discord.DiscordWebhookClient;
import com.cafe.beanorder.notification.sse.AdminNotificationSseService;

/** 알림 리스너 단위 테스트: 큐 포화·Discord 지연이 요청 스레드와 SSE 에 영향을 주지 않는지 */
@ExtendWith(OutputCaptureExtension.class)
class OrderNotificationListenerTest {

	private final CountDownLatch releaseDiscord = new CountDownLatch(1);
	private ThreadPoolTaskExecutor sseExecutor;
	private ThreadPoolTaskExecutor discordExecutor;

	@AfterEach
	void tear_down() {
		releaseDiscord.countDown();
		if (sseExecutor != null) {
			sseExecutor.shutdown();
		}
		if (discordExecutor != null) {
			discordExecutor.shutdown();
		}
	}

	@Test
	void slow_discord_does_not_block_admin_sse() throws Exception {
		AdminNotificationSseService sseService = mock(AdminNotificationSseService.class);
		DiscordWebhookClient discordClient = mock(DiscordWebhookClient.class);
		when(discordClient.is_enabled()).thenReturn(true);
		when(discordClient.send_order_accepted(any())).thenAnswer(invocation -> {
			releaseDiscord.await(5, TimeUnit.SECONDS); // Discord 가 오래 걸리는 상황
			return DiscordWebhookClient.Result.SUCCESS;
		});
		sseExecutor = executor(2, 10);
		discordExecutor = executor(1, 10);
		OrderNotificationListener listener = new OrderNotificationListener(sseService, discordClient, sseExecutor,
				discordExecutor);

		long started = System.nanoTime();
		listener.on_order_accepted(event(1L));
		listener.on_order_accepted(event(2L));
		long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

		// 요청 스레드는 큐에 넣고 바로 돌아오고, SSE 는 Discord 를 기다리지 않고 두 건 모두 전송된다.
		assertThat(elapsedMillis).isLessThan(1000);
		verify(sseService, timeout(1000).times(2)).broadcast_order_accepted(any());
	}

	@Test
	void full_queue_drops_notification_without_throwing(CapturedOutput output) throws Exception {
		AdminNotificationSseService sseService = mock(AdminNotificationSseService.class);
		DiscordWebhookClient discordClient = mock(DiscordWebhookClient.class);
		when(discordClient.is_enabled()).thenReturn(true);
		when(discordClient.send_order_accepted(any())).thenAnswer(invocation -> {
			releaseDiscord.await(5, TimeUnit.SECONDS);
			return DiscordWebhookClient.Result.SUCCESS;
		});
		sseExecutor = executor(1, 1);
		discordExecutor = executor(1, 1); // 작업 1개 실행 중 + 큐 1개 = 이후는 거절
		OrderNotificationListener listener = new OrderNotificationListener(sseService, discordClient, sseExecutor,
				discordExecutor);

		Thread callerThread = Thread.currentThread();
		for (long orderId = 1; orderId <= 10; orderId++) {
			long id = orderId;
			assertThatCode(() -> listener.on_order_accepted(event(id))).doesNotThrowAnyException();
		}
		assertThat(Thread.currentThread()).isSameAs(callerThread);
		assertThat(output.getAll()).contains("주문 알림 큐 포화로 건너뜀 channel=discord");
		// 거절 로그에는 채널·이벤트 ID·주문 번호만 남는다
		assertThat(output.getAll()).containsPattern("channel=discord eventId=[0-9a-f-]{36} orderId=\\d+")
			.doesNotContain("discord.com/api/webhooks");
	}

	@Test
	void executors_from_config_are_bounded_and_abort_when_full() {
		NotificationConfig config = new NotificationConfig();
		NotificationProperties properties = new NotificationProperties(
				new NotificationProperties.Sse(5, java.time.Duration.ofMinutes(1), java.time.Duration.ofSeconds(15)),
				new NotificationProperties.Executor(7, 3),
				new NotificationProperties.Discord("", java.time.Duration.ofSeconds(1), java.time.Duration.ofSeconds(1),
						1, java.time.Duration.ofSeconds(1), java.time.Duration.ofSeconds(1)));
		sseExecutor = config.adminNotificationSseExecutor(properties);
		discordExecutor = config.discordNotificationExecutor(properties);
		sseExecutor.initialize();
		discordExecutor.initialize();

		assertThat(sseExecutor.getQueueCapacity()).isEqualTo(7);
		assertThat(discordExecutor.getQueueCapacity()).isEqualTo(3);
		assertThat(discordExecutor.getMaxPoolSize()).isEqualTo(1);
		assertThat(sseExecutor.getThreadPoolExecutor().getRejectedExecutionHandler())
			.isInstanceOf(ThreadPoolExecutor.AbortPolicy.class);
		assertThat(discordExecutor.getThreadPoolExecutor().getRejectedExecutionHandler())
			.isInstanceOf(ThreadPoolExecutor.AbortPolicy.class);
	}

	private static ThreadPoolTaskExecutor executor(int poolSize, int queueCapacity) {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(poolSize);
		executor.setMaxPoolSize(poolSize);
		executor.setQueueCapacity(queueCapacity);
		executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
		executor.initialize();
		return executor;
	}

	private static OrderAcceptedEvent event(Long orderId) {
		return new OrderAcceptedEvent(UUID.randomUUID().toString(), orderId, LocalDateTime.of(2026, 11, 30, 10, 0),
				false, LocalDate.of(2026, 11, 30), 1, 5000, 1, 5000);
	}

}
