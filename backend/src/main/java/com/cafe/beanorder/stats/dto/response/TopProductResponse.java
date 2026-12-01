package com.cafe.beanorder.stats.dto.response;

import com.cafe.beanorder.stats.repository.projection.ProductSalesRow;

import com.cafe.beanorder.product.entity.Origin;

/**
 * 많이 팔린 상품 응답. rank 는 1부터 시작한다.
 * isDeleted 가 true 면 지금은 삭제(판매 중지)됐지만 기간 안에 팔린 상품이다.
 */
public record TopProductResponse(int rank, Long productId, String productName, Origin origin, boolean isDeleted,
	long quantity, long sales) {

	public static TopProductResponse of(int rank, ProductSalesRow row) {
		return new TopProductResponse(rank, row.productId(), row.productName(), row.origin(),
			Boolean.TRUE.equals(row.isDeleted()), row.quantity(), row.sales());
	}
}
