package com.cafe.beanorder.order.dto.request;

import com.cafe.beanorder.order.entity.OrderStatus;

import jakarta.validation.constraints.NotNull;

/** 관리자 주문 상태 변경 요청. 현재는 CANCELLED 만 허용한다. */
public record OrderStatusRequest(
		@NotNull OrderStatus status) {
}