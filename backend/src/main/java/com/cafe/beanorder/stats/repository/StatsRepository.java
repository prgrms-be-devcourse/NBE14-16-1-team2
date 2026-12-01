package com.cafe.beanorder.stats.repository;

import com.cafe.beanorder.stats.dto.response.DailySalesResponse;
import com.cafe.beanorder.stats.dto.response.MonthlySalesResponse;
import com.cafe.beanorder.stats.repository.projection.ProductSalesRow;
import com.cafe.beanorder.stats.repository.projection.SalesTotal;
import com.cafe.beanorder.stats.repository.projection.StatusCount;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.cafe.beanorder.order.entity.Order;
import com.cafe.beanorder.order.entity.OrderStatus;

/**
 * 관리자 통계용 집계 쿼리 (읽기 전용).
 *
 * <ul>
 *   <li>주문 저장·수정은 order 패키지의 OrderRepository 가 담당하고, 여기서는 조회·집계만 한다.</li>
 *   <li>매출 = 주문 당시 단가(order_item.order_price) × 수량. 상품 가격을 바꾸거나 삭제해도 과거 매출은 그대로다.</li>
 *   <li>단가 × 수량이 int 범위를 넘지 않도록 long 으로 바꾼 뒤 곱한다.</li>
 *   <li>기간은 주문 시각(ordered_at) 기준이며 start 이상, end 미만이다.</li>
 * </ul>
 */
public interface StatsRepository extends Repository<Order, Long> {

	/** 기간 합계: 주문 수, 매출, 판매 수량 (제외할 상태의 주문은 빼고 계산) */
	@Query("""
		select new com.cafe.beanorder.stats.repository.projection.SalesTotal(
			count(distinct o.id),
			coalesce(sum(cast(i.orderPrice as long) * i.quantity), 0L),
			coalesce(sum(cast(i.quantity as long)), 0L))
		from Order o join o.orderItems i
		where o.status <> :excludedStatus
		  and o.orderedAt >= :start and o.orderedAt < :end
		""")
	SalesTotal sum_sales(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
		@Param("excludedStatus") OrderStatus excludedStatus);

	/** 기간 안의 상태별 주문 수 (취소 포함) */
	@Query("""
		select new com.cafe.beanorder.stats.repository.projection.StatusCount(o.status, count(o))
		from Order o
		where o.orderedAt >= :start and o.orderedAt < :end
		group by o.status
		""")
	List<StatusCount> count_by_status(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

	/** 배송 예정일이 deliveryDate 인 주문의 수와 금액 (제외할 상태의 주문은 빼고 계산) */
	@Query("""
		select new com.cafe.beanorder.stats.repository.projection.SalesTotal(
			count(distinct o.id),
			coalesce(sum(cast(i.orderPrice as long) * i.quantity), 0L),
			coalesce(sum(cast(i.quantity as long)), 0L))
		from Order o join o.orderItems i
		where o.status <> :excludedStatus
		  and o.deliveryDate = :deliveryDate
		""")
	SalesTotal sum_by_delivery_date(@Param("deliveryDate") LocalDate deliveryDate,
		@Param("excludedStatus") OrderStatus excludedStatus);

	/** 일별 매출. 주문이 있는 날만 나온다 (빈 날은 서비스에서 0으로 채운다). */
	@Query("""
		select new com.cafe.beanorder.stats.dto.response.DailySalesResponse(
			cast(o.orderedAt as LocalDate),
			count(distinct o.id),
			coalesce(sum(cast(i.orderPrice as long) * i.quantity), 0L))
		from Order o join o.orderItems i
		where o.status <> :excludedStatus
		  and o.orderedAt >= :start and o.orderedAt < :end
		group by cast(o.orderedAt as LocalDate)
		""")
	List<DailySalesResponse> sum_daily_sales(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
		@Param("excludedStatus") OrderStatus excludedStatus);

	/** 월별 매출 (start~end 는 한 해). 주문이 있는 달만 나온다. */
	@Query("""
		select new com.cafe.beanorder.stats.dto.response.MonthlySalesResponse(
			extract(month from o.orderedAt),
			count(distinct o.id),
			coalesce(sum(cast(i.orderPrice as long) * i.quantity), 0L))
		from Order o join o.orderItems i
		where o.status <> :excludedStatus
		  and o.orderedAt >= :start and o.orderedAt < :end
		group by extract(month from o.orderedAt)
		""")
	List<MonthlySalesResponse> sum_monthly_sales(@Param("start") LocalDateTime start,
		@Param("end") LocalDateTime end, @Param("excludedStatus") OrderStatus excludedStatus);

	/**
	 * 많이 팔린 상품 순위. 판매 수량 → 매출 → 상품 ID 순서로 정렬하고, pageable 크기만큼 자른다.
	 * 삭제된 상품도 판매 기록이 있으면 포함한다 (상품명·원산지는 현재 상품 정보).
	 */
	@Query("""
		select new com.cafe.beanorder.stats.repository.projection.ProductSalesRow(
			p.id, p.productName, p.origin, p.isDeleted,
			sum(cast(i.quantity as long)),
			sum(cast(i.orderPrice as long) * i.quantity))
		from Order o join o.orderItems i join i.product p
		where o.status <> :excludedStatus
		  and o.orderedAt >= :start and o.orderedAt < :end
		group by p.id, p.productName, p.origin, p.isDeleted
		order by sum(cast(i.quantity as long)) desc, sum(cast(i.orderPrice as long) * i.quantity) desc, p.id asc
		""")
	List<ProductSalesRow> find_top_products(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
		@Param("excludedStatus") OrderStatus excludedStatus, Pageable pageable);
}
