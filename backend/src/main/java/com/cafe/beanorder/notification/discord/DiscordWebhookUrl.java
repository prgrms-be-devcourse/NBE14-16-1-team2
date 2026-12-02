package com.cafe.beanorder.notification.discord;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * DISCORD_WEBHOOK_URL 형식 검증.
 * 허용: https://(discord.com|discordapp.com|ptb.discord.com|canary.discord.com)/api[/v{n}]/webhooks/{숫자 ID}/{토큰}
 * 사용자 정보·포트·쿼리·fragment 가 있으면 거부한다.
 * 오류 메시지에는 주소(웹훅 토큰 포함)를 넣지 않는다.
 */
public final class DiscordWebhookUrl {

	private static final Set<String> ALLOWED_HOSTS = Set.of("discord.com", "discordapp.com", "ptb.discord.com",
			"canary.discord.com");
	private static final Pattern WEBHOOK_PATH = Pattern.compile("^/api(/v\\d+)?/webhooks/\\d+/[A-Za-z0-9_-]+$");
	private static final String INVALID_MESSAGE = "DISCORD_WEBHOOK_URL 형식이 올바르지 않습니다. "
			+ "Discord 채널 설정 > 연동 > 웹후크에서 복사한 https://discord.com/api/webhooks/... 주소를 그대로 넣으세요.";

	private DiscordWebhookUrl() {
	}

	public static URI parse(String value) {
		URI uri;
		try {
			uri = new URI(value.trim());
		}
		catch (URISyntaxException exception) {
			throw new IllegalStateException(INVALID_MESSAGE);
		}
		boolean valid = "https".equalsIgnoreCase(uri.getScheme())
				&& uri.getHost() != null && ALLOWED_HOSTS.contains(uri.getHost().toLowerCase())
				&& uri.getRawUserInfo() == null
				&& uri.getPort() == -1
				&& uri.getRawQuery() == null
				&& uri.getRawFragment() == null
				&& uri.getRawPath() != null && WEBHOOK_PATH.matcher(uri.getRawPath()).matches();
		if (!valid) {
			throw new IllegalStateException(INVALID_MESSAGE);
		}
		return uri;
	}

}
