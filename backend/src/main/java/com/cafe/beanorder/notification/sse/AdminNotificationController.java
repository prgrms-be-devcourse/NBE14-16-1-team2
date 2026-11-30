package com.cafe.beanorder.notification.sse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.cafe.beanorder.global.error.BusinessException;
import com.cafe.beanorder.global.error.ErrorCode;
import com.cafe.beanorder.global.security.AdminTokenAuthenticationFilter;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 실시간 알림 SSE.
 * /api/admin/** 이므로 기존 Bearer 토큰 인증이 그대로 적용된다. 토큰은 Authorization 헤더로만 받는다. (쿼리 사용 안 함)
 * 프론트는 헤더를 보낼 수 있는 fetch 스트리밍으로 연결한다. (EventSource 는 헤더를 보낼 수 없음)
 */
@RestController
@RequiredArgsConstructor
public class AdminNotificationController {

	private final AdminNotificationSseService adminNotificationSseService;

	@GetMapping("/api/admin/notifications/stream")
	public SseEmitter stream(HttpServletRequest request, HttpServletResponse response) {
		String token = AdminTokenAuthenticationFilter.extract_bearer_token(request);
		if (token == null) {
			throw new BusinessException(ErrorCode.UNAUTHORIZED);
		}
		// 프록시·CDN 이 이벤트를 모아 두거나 압축하지 않고 바로 전달하도록
		response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform");
		response.setHeader("X-Accel-Buffering", "no");
		return adminNotificationSseService.connect(token);
	}

}
