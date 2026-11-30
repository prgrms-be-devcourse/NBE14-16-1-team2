package com.cafe.beanorder.notification;

import java.net.http.HttpClient;
import java.util.concurrent.ThreadPoolExecutor;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import com.cafe.beanorder.notification.discord.DiscordWebhookClient;
import com.cafe.beanorder.notification.discord.DiscordWebhookUrl;

import tools.jackson.databind.json.JsonMapper;

/**
 * 주문 알림 실행기·Discord 클라이언트 설정.
 *
 * <ul>
 *   <li>SSE 전송과 Discord 전송은 서로 다른 실행기를 쓴다. Discord 가 느리거나 재시도 대기 중이어도 SSE 는 막히지 않는다.</li>
 *   <li>두 실행기 모두 큐 용량이 정해져 있고(무제한 큐 아님), 가득 차면 AbortPolicy 로 거절한다.
 *       거절은 OrderNotificationListener 가 잡아 로그만 남기므로 주문 응답에 전파되지 않는다.
 *       요청 스레드에서 대신 실행하는 CallerRunsPolicy 는 쓰지 않는다.</li>
 *   <li>Discord 실행기는 스레드 1개로 순서대로 보낸다. (웹훅 rate limit 을 덜 건드리도록)</li>
 * </ul>
 */
@Configuration
@EnableConfigurationProperties(NotificationProperties.class)
public class NotificationConfig {

	public static final String SSE_EXECUTOR = "adminNotificationSseExecutor";
	public static final String DISCORD_EXECUTOR = "discordNotificationExecutor";

	@Bean(name = SSE_EXECUTOR)
	public ThreadPoolTaskExecutor adminNotificationSseExecutor(NotificationProperties properties) {
		return bounded_executor("admin-sse-", 2, properties.executor().sseQueueCapacity());
	}

	@Bean(name = DISCORD_EXECUTOR)
	public ThreadPoolTaskExecutor discordNotificationExecutor(NotificationProperties properties) {
		return bounded_executor("discord-", 1, properties.executor().discordQueueCapacity());
	}

	/** DISCORD_WEBHOOK_URL 이 없으면 null 이 아닌 '비활성' 클라이언트를 만든다. 형식이 틀리면 시작을 중단한다. */
	@Bean
	public DiscordWebhookClient discordWebhookClient(NotificationProperties properties, JsonMapper jsonMapper) {
		NotificationProperties.Discord discord = properties.discord();
		if (!discord.is_enabled()) {
			return DiscordWebhookClient.disabled();
		}
		HttpClient httpClient = HttpClient.newBuilder()
			.connectTimeout(discord.connectTimeout())
			.followRedirects(HttpClient.Redirect.NEVER)
			.build();
		return new DiscordWebhookClient(httpClient, DiscordWebhookUrl.parse(discord.webhookUrl()), discord, jsonMapper,
				DiscordWebhookClient.THREAD_SLEEPER);
	}

	private static ThreadPoolTaskExecutor bounded_executor(String threadNamePrefix, int poolSize, int queueCapacity) {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setThreadNamePrefix(threadNamePrefix);
		executor.setCorePoolSize(poolSize);
		executor.setMaxPoolSize(poolSize);
		executor.setQueueCapacity(queueCapacity);
		executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
		// 종료 시 남은 알림은 기다리지 않는다. (메모리 큐 한계: 재시작 시 미처리 작업 소멸, 문서에 명시)
		executor.setWaitForTasksToCompleteOnShutdown(false);
		return executor;
	}

}
