package com.cafe.beanorder.notification.discord;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

import com.cafe.beanorder.BeanOrderApplication;
import com.cafe.beanorder.notification.NotificationProperties;

/** DISCORD_WEBHOOK_URL 검증과 미설정 시 비활성화 */
@ExtendWith(OutputCaptureExtension.class)
class DiscordWebhookConfigTest {

	private static final String SECRET_TOKEN = "config-test-secret-token";

	@Test
	void accepts_only_discord_https_webhook_urls() {
		for (String valid : List.of("https://discord.com/api/webhooks/123/" + SECRET_TOKEN,
				"https://discordapp.com/api/webhooks/123/abc_DEF-9",
				"https://canary.discord.com/api/v10/webhooks/123/abc", " https://ptb.discord.com/api/webhooks/1/a ")) {
			assertThat(DiscordWebhookUrl.parse(valid).getScheme()).isEqualTo("https");
		}
		for (String invalid : List.of("http://discord.com/api/webhooks/123/" + SECRET_TOKEN,
				"https://evil.example.com/api/webhooks/123/" + SECRET_TOKEN,
				"https://discord.com.evil.example/api/webhooks/123/abc",
				"https://user:pw@discord.com/api/webhooks/123/abc",
				"https://discord.com:8443/api/webhooks/123/abc",
				"https://discord.com/api/webhooks/abc/" + SECRET_TOKEN,
				"https://discord.com/api/webhooks/123/" + SECRET_TOKEN + "?wait=true",
				"https://discord.com/api/webhooks/123/", "https://discord.com/channels/1/2", "not a url", "discord")) {
			assertThatThrownBy(() -> DiscordWebhookUrl.parse(invalid))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("DISCORD_WEBHOOK_URL")
				.message().doesNotContain(SECRET_TOKEN);
		}
	}

	@Test
	void properties_to_string_hides_webhook_url() {
		NotificationProperties.Discord discord = new NotificationProperties.Discord(
				"https://discord.com/api/webhooks/123/" + SECRET_TOKEN, Duration.ofSeconds(1), Duration.ofSeconds(1), 1,
				Duration.ofSeconds(1), Duration.ofSeconds(1));
		assertThat(discord.toString()).doesNotContain(SECRET_TOKEN).contains("[PROTECTED]");
	}

	@Test
	void missing_webhook_url_disables_discord_only() {
		try (ConfigurableApplicationContext context = start("--app.notification.discord.webhook-url=")) {
			assertThat(context.getBean(DiscordWebhookClient.class).is_enabled()).isFalse();
		}
	}

	@Test
	void valid_webhook_url_enables_discord() {
		try (ConfigurableApplicationContext context = start(
				"--app.notification.discord.webhook-url=https://discord.com/api/webhooks/123/" + SECRET_TOKEN)) {
			assertThat(context.getBean(DiscordWebhookClient.class).is_enabled()).isTrue();
		}
	}

	@Test
	void invalid_webhook_url_stops_startup_without_printing_it(CapturedOutput output) {
		Throwable failure = catchThrowable(
				() -> start("--app.notification.discord.webhook-url=http://evil.example.com/hook/" + SECRET_TOKEN).close());

		assertThat(failure).isNotNull();
		List<String> messages = new ArrayList<>();
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			messages.add(String.valueOf(cause.getMessage()));
		}
		assertThat(messages).anyMatch(message -> message.contains("DISCORD_WEBHOOK_URL 형식이 올바르지 않습니다"));
		assertThat(output.getAll()).doesNotContain(SECRET_TOKEN);
	}

	private static ConfigurableApplicationContext start(String... overrides) {
		List<String> args = new ArrayList<>(List.of("--server.port=0",
				"--spring.datasource.url=jdbc:h2:mem:discord-config-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1"));
		args.addAll(List.of(overrides));
		return new SpringApplicationBuilder(BeanOrderApplication.class).profiles("test").run(args.toArray(String[]::new));
	}

}
