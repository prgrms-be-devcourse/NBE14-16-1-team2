package com.cafe.beanorder.stats;

import java.time.LocalDate;

/** 일별 매출 응답. 주문이 없는 날은 orderCount·sales 가 0이다. */
public record DailySalesResponse(LocalDate date, Long orderCount, Long sales) {

	static DailySalesResponse empty(LocalDate date) {
		return new DailySalesResponse(date, 0L, 0L);
	}
}
