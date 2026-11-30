package com.cafe.beanorder.stats;

import com.cafe.beanorder.order.OrderStatus;

/** 집계 쿼리 결과: 상태별 주문 수 (StatsRepository 내부용). */
public record StatusCount(OrderStatus status, Long orderCount) {
}
