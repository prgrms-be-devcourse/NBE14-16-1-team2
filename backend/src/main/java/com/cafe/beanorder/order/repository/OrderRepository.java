package com.cafe.beanorder.order.repository;

import com.cafe.beanorder.order.entity.Order;
import com.cafe.beanorder.order.entity.OrderStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {

        /**
     * 관리자 주문 목록 1단계: 조건에 맞는 주문 번호만 한 페이지만큼 고른다. (최신순)
     * 주문 상품까지 한 번에 가져오는 join fetch와 페이지 자르기를 같이 쓰면, DB가 아니라 메모리에서 잘라서 번호만 먼저 자른다.
     * emailPattern·addressPattern은 서비스에서 만든 '%검색어%' (검색어가 없으면 '%' = 전부).
     */
    @Query(value = """
            select o.id from Order o
            where (:status is null or o.status = :status)
              and lower(o.email) like :emailPattern escape '\\'
              and lower(o.address) like :addressPattern escape '\\'
              and (:deliveryDateFrom is null or o.deliveryDate >= :deliveryDateFrom)
              and (:deliveryDateTo is null or o.deliveryDate <= :deliveryDateTo)
            order by o.orderedAt desc, o.id desc
            """,
            countQuery = """
            select count(o) from Order o
            where (:status is null or o.status = :status)
              and lower(o.email) like :emailPattern escape '\\'
              and lower(o.address) like :addressPattern escape '\\'
              and (:deliveryDateFrom is null or o.deliveryDate >= :deliveryDateFrom)
              and (:deliveryDateTo is null or o.deliveryDate <= :deliveryDateTo)
            """)
    Page<Long> search_order_ids(@Param("status") OrderStatus status,
                                @Param("emailPattern") String emailPattern,
                                @Param("addressPattern") String addressPattern,
                                @Param("deliveryDateFrom") LocalDate deliveryDateFrom,
                                @Param("deliveryDateTo") LocalDate deliveryDateTo,
                                Pageable pageable);

    /** 관리자 주문 목록 2단계: 고른 번호의 주문을 주문 상품과 함께 한 번에 가져온다. (순서는 서비스에서 맞춘다) */
    @Query("""
            select distinct o from Order o
            left join fetch o.orderItems
            where o.id in :orderIds
            """)
    List<Order> find_all_with_items(@Param("orderIds") List<Long> orderIds);

    	/** 주문 병합 대상: 자기 자신을 뺀, 같은 이메일·배송일·주소의 다른 주문 (오래된 순) */
	@Query("""
		select o from Order o
		where o.id <> :orderId
		  and o.email = :email
		  and o.deliveryDate = :deliveryDate
		  and trim(o.address) = :address
		  and o.status = :status
		order by o.orderedAt asc
		""")
	List<Order> find_merge_targets(@Param("orderId") Long orderId,
			@Param("email") String email,
			@Param("deliveryDate") LocalDate deliveryDate,
			@Param("address") String address,
			@Param("status") OrderStatus status);

    	/**
	 * 스케줄러용 일괄 상태 변경: from 상태이면서 배송 예정일이 lastDeliveryDate 이하인 주문을 to 상태로 바꾼다.
	 * "이하"로 잡아서 서버 중단으로 놓친 날의 주문도 다음 실행 때 함께 처리한다.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
		update Order o
		set o.status = :to
		where o.status = :from
		  and o.deliveryDate <= :lastDeliveryDate
		""")
	int update_status_until(@Param("from") OrderStatus from,
			@Param("to") OrderStatus to,
			@Param("lastDeliveryDate") LocalDate lastDeliveryDate);

    // 자기 자신 제외 조건 없음, 새 주문용
    @Query("""
		select o from Order o
		where o.email = :email
		  and o.deliveryDate = :deliveryDate
		  and trim(o.address) = :address
		  and o.status = :status
		order by o.orderedAt asc
		""")
    List<Order> find_merge_targets_when_new_order(
           @Param("email") String email,
           @Param("deliveryDate") LocalDate deliveryDate,
           @Param("address") String address,
           @Param("status") OrderStatus status);

}
