package com.cafe.beanorder.stats.dto.response;

import java.time.LocalDate;

/**
 * 기간 요약 응답.
 *
 * <ul>
 *   <li>from·to: 실제로 적용된 기간 (요청에 없으면 기본값)</li>
 *   <li>totalSales·orderCount·averageOrderAmount·itemQuantity: 취소 주문 제외</li>
 *   <li>statusCounts: 기간 안의 상태별 주문 수 (취소 포함)</li>
 *   <li>todayDelivery: 배송 예정일이 오늘인 주문 (취소 제외, 기간과 무관)</li>
 * </ul>
 */
public record SalesSummaryResponse(
		LocalDate from,
		LocalDate to,
		long totalSales,
		long orderCount,
		long averageOrderAmount,
		long itemQuantity,
		StatusCounts statusCounts,
		TodayDelivery todayDelivery) {

	/** 상태별 주문 수 */
	public record StatusCounts(long ordered, long shipping, long delivered, long cancelled) {
	}

	/** 오늘 배송할 주문 수와 금액 */
	public record TodayDelivery(LocalDate date, long orderCount, long sales) {
	}
}
