package com.cafe.beanorder.stats.controller;

import com.cafe.beanorder.stats.dto.response.DailySalesResponse;
import com.cafe.beanorder.stats.dto.response.MonthlySalesResponse;
import com.cafe.beanorder.stats.dto.response.SalesSummaryResponse;
import com.cafe.beanorder.stats.dto.response.TopProductResponse;
import com.cafe.beanorder.stats.service.StatsService;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 통계 API (조회 전용).
 * /api/admin/** 이라 global.security 설정이 관리자 Bearer 토큰을 검사한다.
 * 날짜 파라미터는 yyyy-MM-dd 형식이며, 형식이 틀리면 400(INVALID_INPUT).
 */
@RestController
@RequestMapping("/api/admin/stats")
@RequiredArgsConstructor
public class AdminStatsController {

	private final StatsService statsService;

	/** 기간 요약 (매출·주문 수·평균 주문 금액·판매 수량·상태별 주문 수·오늘 배송) → 200 */
	@GetMapping("/summary")
	public SalesSummaryResponse get_summary(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return statsService.get_summary(from, to);
	}

	/** 일별 매출 (기간의 모든 날짜, 주문 없는 날은 0) → 200 */
	@GetMapping("/daily-sales")
	public List<DailySalesResponse> get_daily_sales(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return statsService.get_daily_sales(from, to);
	}

	/** 월별 매출 (1~12월, 주문 없는 달은 0) → 200 */
	@GetMapping("/monthly-sales")
	public List<MonthlySalesResponse> get_monthly_sales(@RequestParam(required = false) Integer year) {
		return statsService.get_monthly_sales(year);
	}

	/** 많이 팔린 상품 순위 (기본 3개, 최대 10개) → 200 */
	@GetMapping("/top-products")
	public List<TopProductResponse> get_top_products(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@RequestParam(required = false) Integer limit) {
		return statsService.get_top_products(from, to, limit);
	}
}
