package com.cafe.beanorder.stats.repository.projection;

/** 집계 쿼리 결과: 주문 수, 매출 합계, 판매 수량 합계 (StatsRepository 내부용). */
public record SalesTotal(Long orderCount, Long sales, Long quantity) {
}
