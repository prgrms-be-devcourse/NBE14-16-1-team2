package com.cafe.beanorder.global.error;

import org.springframework.http.HttpStatus;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 오류 코드와 HTTP 상태, 기본 메시지.
 * 오류 응답의 code 값은 enum 이름을 그대로 사용한다.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

	// 공통
	INVALID_INPUT(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
	UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "관리자 인증에 실패했습니다."),
	RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 리소스를 찾을 수 없습니다."),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 HTTP 메서드입니다."),
	NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "요청한 응답 형식을 지원하지 않습니다."),
	UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 Content-Type 입니다."),
	NOTIFICATION_CONNECTION_LIMIT(HttpStatus.SERVICE_UNAVAILABLE, "실시간 알림 연결이 너무 많습니다. 잠시 후 다시 연결해 주세요."),
	NOTIFICATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "서버가 종료 중이라 실시간 알림에 연결할 수 없습니다. 잠시 후 다시 연결해 주세요."),
	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다. 잠시 후 다시 시도해 주세요."),

	// 상품 (팀 정책 예시로 확정된 코드)
	PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "상품을 찾을 수 없습니다."),

	// 주문 (제안 코드 - 팀 확정 전)
	ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다."),
	ORDER_STATUS_CONFLICT(HttpStatus.CONFLICT, "현재 주문 상태에서는 요청을 처리할 수 없습니다.");

	private final HttpStatus status;
	private final String message;

}
