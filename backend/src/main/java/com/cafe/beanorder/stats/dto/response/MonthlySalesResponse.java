package com.cafe.beanorder.stats.dto.response;

/** 월별 매출 응답 (month: 1~12). 주문이 없는 달은 orderCount·sales 가 0이다. */
public record MonthlySalesResponse(Integer month, Long orderCount, Long sales) {

	public static MonthlySalesResponse empty(int month) {
		return new MonthlySalesResponse(month, 0L, 0L);
	}
}
