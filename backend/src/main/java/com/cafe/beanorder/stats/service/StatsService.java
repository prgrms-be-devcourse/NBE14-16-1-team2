package com.cafe.beanorder.stats.service;

import com.cafe.beanorder.stats.dto.response.DailySalesResponse;
import com.cafe.beanorder.stats.dto.response.MonthlySalesResponse;
import com.cafe.beanorder.stats.dto.response.SalesSummaryResponse;
import com.cafe.beanorder.stats.dto.response.TopProductResponse;
import com.cafe.beanorder.stats.repository.StatsRepository;
import com.cafe.beanorder.stats.repository.projection.ProductSalesRow;
import com.cafe.beanorder.stats.repository.projection.SalesTotal;
import com.cafe.beanorder.stats.repository.projection.StatusCount;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.cafe.beanorder.global.error.BusinessException;
import com.cafe.beanorder.global.error.ErrorCode;
import com.cafe.beanorder.order.entity.OrderStatus;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 통계 (조회 전용, 주문 데이터를 바꾸지 않는다).
 *
 * <ul>
 *   <li>매출·주문 수에서는 취소(CANCELLED) 주문을 뺀다. 접수·배송 중·배송 완료 주문은 포함한다.</li>
 *   <li>날짜는 주문 시각(ordered_at, Asia/Seoul) 기준이다.</li>
 *   <li>기간을 주지 않으면 오늘까지 최근 30일, 연도를 주지 않으면 올해를 쓴다.</li>
 *   <li>기간은 최대 366일. from 이 to 보다 늦거나 범위를 넘으면 400(INVALID_INPUT).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StatsService {

	static final int DEFAULT_PERIOD_DAYS = 30;
	static final int MAX_PERIOD_DAYS = 366;
	static final int DEFAULT_TOP_LIMIT = 3;
	static final int MAX_TOP_LIMIT = 10;

	private static final OrderStatus EXCLUDED_STATUS = OrderStatus.CANCELLED;

	private final StatsRepository statsRepository;
	private final Clock clock;

	public SalesSummaryResponse get_summary(LocalDate from, LocalDate to) {
		Period period = resolve_period(from, to);
		SalesTotal total = statsRepository.sum_sales(period.start(), period.end(), EXCLUDED_STATUS);

		Map<OrderStatus, Long> countByStatus = statsRepository.count_by_status(period.start(), period.end())
			.stream()
			.collect(Collectors.toMap(StatusCount::status, StatusCount::orderCount));
		SalesSummaryResponse.StatusCounts statusCounts = new SalesSummaryResponse.StatusCounts(
			countByStatus.getOrDefault(OrderStatus.ORDERED, 0L),
			countByStatus.getOrDefault(OrderStatus.SHIPPING, 0L),
			countByStatus.getOrDefault(OrderStatus.DELIVERED, 0L),
			countByStatus.getOrDefault(OrderStatus.CANCELLED, 0L));

		LocalDate today = LocalDate.now(clock);
		SalesTotal todayTotal = statsRepository.sum_by_delivery_date(today, EXCLUDED_STATUS);
		SalesSummaryResponse.TodayDelivery todayDelivery = new SalesSummaryResponse.TodayDelivery(
			today, todayTotal.orderCount(), todayTotal.sales());

		long orderCount = total.orderCount();
		long averageOrderAmount = orderCount == 0 ? 0 : total.sales() / orderCount;
		return new SalesSummaryResponse(period.from(), period.to(), total.sales(), orderCount, averageOrderAmount,
			total.quantity(), statusCounts, todayDelivery);
	}

	/** 기간의 모든 날짜를 오름차순으로 돌려준다. 주문이 없는 날은 0. */
	public List<DailySalesResponse> get_daily_sales(LocalDate from, LocalDate to) {
		Period period = resolve_period(from, to);
		Map<LocalDate, DailySalesResponse> salesByDate = statsRepository
			.sum_daily_sales(period.start(), period.end(), EXCLUDED_STATUS)
			.stream()
			.collect(Collectors.toMap(DailySalesResponse::date, Function.identity()));

		List<DailySalesResponse> result = new ArrayList<>();
		for (LocalDate date = period.from(); !date.isAfter(period.to()); date = date.plusDays(1)) {
			result.add(salesByDate.getOrDefault(date, DailySalesResponse.empty(date)));
		}
		return result;
	}

	/** 1~12월을 모두 돌려준다. 주문이 없는 달은 0. */
	public List<MonthlySalesResponse> get_monthly_sales(Integer year) {
		int targetYear = year == null ? LocalDate.now(clock).getYear() : year;
		if (targetYear < 2000 || targetYear > 2100) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "연도는 2000~2100 사이로 입력해 주세요.");
		}
		LocalDateTime start = LocalDate.of(targetYear, 1, 1).atStartOfDay();
		LocalDateTime end = start.plusYears(1);
		Map<Integer, MonthlySalesResponse> salesByMonth = statsRepository
			.sum_monthly_sales(start, end, EXCLUDED_STATUS)
			.stream()
			.collect(Collectors.toMap(MonthlySalesResponse::month, Function.identity()));

		List<MonthlySalesResponse> result = new ArrayList<>();
		for (int month = 1; month <= 12; month++) {
			result.add(salesByMonth.getOrDefault(month, MonthlySalesResponse.empty(month)));
		}
		return result;
	}

	/** 판매 수량 순위 (같으면 매출 → 상품 ID 순). 판매 기록이 없으면 빈 목록. */
	public List<TopProductResponse> get_top_products(LocalDate from, LocalDate to, Integer limit) {
		Period period = resolve_period(from, to);
		int size = limit == null ? DEFAULT_TOP_LIMIT : limit;
		if (size < 1 || size > MAX_TOP_LIMIT) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "limit 은 1~" + MAX_TOP_LIMIT + " 사이로 입력해 주세요.");
		}
		List<ProductSalesRow> rows = statsRepository.find_top_products(period.start(), period.end(), EXCLUDED_STATUS,
			PageRequest.of(0, size));

		List<TopProductResponse> result = new ArrayList<>();
		for (int i = 0; i < rows.size(); i++) {
			result.add(TopProductResponse.of(i + 1, rows.get(i)));
		}
		return result;
	}

	// 요청 기간을 정하고 검사한다. 없으면 오늘까지 최근 30일.
	private Period resolve_period(LocalDate from, LocalDate to) {
		LocalDate resolvedTo = to == null ? LocalDate.now(clock) : to;
		LocalDate resolvedFrom = from == null ? resolvedTo.minusDays(DEFAULT_PERIOD_DAYS - 1) : from;
		if (resolvedFrom.isAfter(resolvedTo)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "시작일(from)은 종료일(to)보다 늦을 수 없습니다.");
		}
		if (ChronoUnit.DAYS.between(resolvedFrom, resolvedTo) + 1 > MAX_PERIOD_DAYS) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "기간은 최대 " + MAX_PERIOD_DAYS + "일까지 조회할 수 있습니다.");
		}
		return new Period(resolvedFrom, resolvedTo);
	}

	/** 조회 기간 [from, to] (날짜 포함). 쿼리는 [start, end) 시각 범위로 쓴다. */
	private record Period(LocalDate from, LocalDate to) {

		LocalDateTime start() {
			return from.atStartOfDay();
		}

		LocalDateTime end() {
			return to.plusDays(1).atStartOfDay();
		}
	}
}
