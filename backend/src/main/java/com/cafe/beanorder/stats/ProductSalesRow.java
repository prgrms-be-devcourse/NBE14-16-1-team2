package com.cafe.beanorder.stats;

import com.cafe.beanorder.product.Origin;

/** 집계 쿼리 결과: 상품별 판매 수량·매출 (StatsRepository 내부용, 순위는 서비스에서 붙인다). */
public record ProductSalesRow(Long productId, String productName, Origin origin, Boolean isDeleted, Long quantity,
	Long sales) {
}
