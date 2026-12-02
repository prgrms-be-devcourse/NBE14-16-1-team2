package com.cafe.beanorder.order.service;

import com.cafe.beanorder.order.dto.request.OrderCreateRequest;
import com.cafe.beanorder.order.dto.request.OrderItemRequest;
import com.cafe.beanorder.order.dto.response.OrderCreateResponse;
import com.cafe.beanorder.order.dto.response.OrderItemResponse;
import com.cafe.beanorder.order.entity.Order;
import com.cafe.beanorder.order.entity.OrderItem;
import com.cafe.beanorder.order.entity.OrderStatus;
import com.cafe.beanorder.order.repository.OrderRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import com.cafe.beanorder.global.error.BusinessException;
import com.cafe.beanorder.global.error.ErrorCode;
import com.cafe.beanorder.notification.OrderAcceptedEvent;
import com.cafe.beanorder.product.entity.Origin;
import com.cafe.beanorder.product.entity.Product;
import com.cafe.beanorder.product.repository.ProductRepository;

/**
 * 주문 생성 단위 테스트 (JUnit5 + Mockito).
 * Repository 는 Mock 으로, 시각은 고정 Clock 으로 바꿔 DB 없이 병합·배송일 규칙만 검증한다.
 */
class OrderServiceTest {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
	private static final String EMAIL = "coffee@example.com";
	private static final String ADDRESS = "서울시 강남구 테헤란로 1";

	private OrderRepository orderRepository;
	private ProductRepository productRepository;
	private ApplicationEventPublisher eventPublisher;

	private Product colombia;
	private Product brazil;
	private Product ethiopia;

	@BeforeEach
	void set_up() {
		orderRepository = mock(OrderRepository.class);
		productRepository = mock(ProductRepository.class);
		eventPublisher = mock(ApplicationEventPublisher.class);

		colombia = product(1L, "Colombia Narino", 5000);
		brazil = product(2L, "Brazil Serra Do Caparao", 6000);
		ethiopia = product(3L, "Ethiopia Sidamo", 7000);

		when(productRepository.findByIdAndIsDeletedFalse(1L)).thenReturn(Optional.of(colombia));
		when(productRepository.findByIdAndIsDeletedFalse(2L)).thenReturn(Optional.of(brazil));
		when(productRepository.findByIdAndIsDeletedFalse(3L)).thenReturn(Optional.of(ethiopia));

		// 💡 save 는 받은 주문을 그대로 돌려주게 해서, 응답이 저장된 주문 기준으로 만들어지는지 본다
		when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
		// 기본값: 병합 대상 없음
		when(orderRepository.find_merge_targets_when_new_order(any(), any(), any(), any())).thenReturn(List.of());
	}

	// ===== 새 주문 =====

	@Test
	void creates_new_order_when_no_merge_target() {
		OrderService service = service_at(TODAY.atTime(10, 0));

		OrderCreateResponse response = service.create_order(request(ADDRESS, item(1L, 2), item(2L, 1)));

		assertThat(response.merged()).isFalse();
		assertThat(response.status()).isEqualTo(OrderStatus.ORDERED);
		assertThat(response.orderedAt()).isEqualTo(TODAY.atTime(10, 0));
		assertThat(response.totalPrice()).isEqualTo(5000L * 2 + 6000L);
		assertThat(response.items()).extracting(OrderItemResponse::productName)
			.containsExactly("Colombia Narino", "Brazil Serra Do Caparao");
		verify(orderRepository, times(1)).save(any(Order.class));
	}

	// ===== 14시 기준 배송일 (경계값) =====

	@Test
	void order_at_13_59_59_is_delivered_today() {
		OrderService service = service_at(TODAY.atTime(13, 59, 59));

		OrderCreateResponse response = service.create_order(request(ADDRESS, item(1L, 1)));

		assertThat(response.deliveryDate()).isEqualTo(TODAY);
		verify(orderRepository).find_merge_targets_when_new_order(EMAIL, TODAY, ADDRESS, OrderStatus.ORDERED);
	}

	@Test
	void order_at_14_00_00_is_delivered_tomorrow() {
		OrderService service = service_at(TODAY.atTime(14, 0, 0));

		OrderCreateResponse response = service.create_order(request(ADDRESS, item(1L, 1)));

		assertThat(response.deliveryDate()).isEqualTo(TODAY.plusDays(1));
		// 💡 병합 대상도 '내일 배송' 그룹에서 찾아야 한다
		verify(orderRepository).find_merge_targets_when_new_order(EMAIL, TODAY.plusDays(1), ADDRESS,
			OrderStatus.ORDERED);
	}

	// ===== 배송 그룹 경계 시나리오: 두 주문을 이어서 넣었을 때 =====

	@Test
	void orders_at_13_59_59_and_14_00_00_with_same_email_and_address_are_not_merged() {
		// 1) 13:59:59 주문 → 오늘 배송 그룹으로 새로 저장된다
		OrderCreateResponse first = service_at(TODAY.atTime(13, 59, 59))
			.create_order(request(ADDRESS, item(1L, 1)));
		Order todayOrder = captured_saved_order();
		// 💡 '오늘 배송' 그룹으로 물어볼 때만 방금 주문이 병합 대상으로 나오게 한다.
		//    '내일 배송' 그룹은 set_up 의 기본 stub(any → 빈 목록)이 그대로 적용된다.
		when(orderRepository.find_merge_targets_when_new_order(EMAIL, TODAY, ADDRESS, OrderStatus.ORDERED))
			.thenReturn(List.of(todayOrder));

		// 2) 1초 뒤 14:00:00, 같은 이메일·주소로 다시 주문
		OrderCreateResponse second = service_at(TODAY.atTime(14, 0, 0))
			.create_order(request(ADDRESS, item(1L, 2)));

		assertThat(first.deliveryDate()).isEqualTo(TODAY);
		assertThat(second.deliveryDate()).isEqualTo(TODAY.plusDays(1));
		// 배송 그룹이 달라서 병합되지 않고 새 주문으로 저장된다
		assertThat(second.merged()).isFalse();
		verify(orderRepository, times(2)).save(any(Order.class));
		verify(orderRepository).find_merge_targets_when_new_order(EMAIL, TODAY.plusDays(1), ADDRESS,
			OrderStatus.ORDERED);
		// 13:59:59 주문은 그대로 (수량 1)
		assertThat(todayOrder.getOrderItems()).singleElement()
			.extracting(OrderItem::getQuantity).isEqualTo(1);
	}

	@Test
	void orders_at_13_00_00_and_13_59_59_with_same_email_and_address_are_merged() {
		// 대조군: 둘 다 14시 전이면 같은 '오늘 배송' 그룹이라 합쳐진다
		service_at(TODAY.atTime(13, 0, 0)).create_order(request(ADDRESS, item(1L, 1)));
		Order todayOrder = captured_saved_order();
		when(orderRepository.find_merge_targets_when_new_order(EMAIL, TODAY, ADDRESS, OrderStatus.ORDERED))
			.thenReturn(List.of(todayOrder));

		OrderCreateResponse second = service_at(TODAY.atTime(13, 59, 59))
			.create_order(request(ADDRESS, item(1L, 2)));

		assertThat(second.merged()).isTrue();
		assertThat(second.deliveryDate()).isEqualTo(TODAY);
		assertThat(second.items()).singleElement()
			.extracting(OrderItemResponse::quantity).isEqualTo(3);
		// 두 번째 주문은 저장되지 않고 첫 주문에 합쳐진다 (save 는 첫 주문 1번뿐)
		verify(orderRepository, times(1)).save(any(Order.class));
	}

	@Test
	void order_after_14_yesterday_and_order_before_14_today_share_delivery_group_and_are_merged() {
		// 💡 자정을 넘는 경우: 주문 '날짜'가 달라도 배송 예정일이 같으면 같은 그룹이다
		//    어제 15:00 주문 → 오늘 배송, 오늘 09:00 주문 → 오늘 배송
		LocalDate yesterday = TODAY.minusDays(1);
		Order yesterdayAfternoonOrder = Order.create(EMAIL, ADDRESS, "06234", yesterday.atTime(15, 0), TODAY);
		yesterdayAfternoonOrder.add_order_item(colombia, 1);
		when(orderRepository.find_merge_targets_when_new_order(EMAIL, TODAY, ADDRESS, OrderStatus.ORDERED))
			.thenReturn(List.of(yesterdayAfternoonOrder));

		OrderCreateResponse response = service_at(TODAY.atTime(9, 0))
			.create_order(request(ADDRESS, item(2L, 1)));

		assertThat(response.merged()).isTrue();
		assertThat(response.deliveryDate()).isEqualTo(TODAY);
		// 병합 결과는 먼저 들어온 주문 기준 (어제 15:00)
		assertThat(response.orderedAt()).isEqualTo(yesterday.atTime(15, 0));
		assertThat(response.items()).extracting(OrderItemResponse::productId).containsExactly(1L, 2L);
		verify(orderRepository, never()).save(any(Order.class));
	}

	// ===== 병합 =====

	@Test
	void merges_into_existing_order_and_adds_quantity_for_same_product() {
		Order existing = Order.create(EMAIL, ADDRESS, "06234", TODAY.atTime(9, 0), TODAY);
		existing.add_order_item(colombia, 2);
		when(orderRepository.find_merge_targets_when_new_order(any(), any(), any(), any()))
			.thenReturn(List.of(existing));
		OrderService service = service_at(TODAY.atTime(11, 0));

		OrderCreateResponse response = service.create_order(request(ADDRESS, item(1L, 1), item(2L, 3)));

		assertThat(response.merged()).isTrue();
		// 같은 상품(1번)은 2 + 1 = 3, 새 상품(2번)은 한 줄 추가
		assertThat(response.items()).extracting(OrderItemResponse::productId, OrderItemResponse::quantity)
			.containsExactly(tuple(1L, 3), tuple(2L, 3));
		// 💡 병합 결과는 기존 주문 기준 (처음 주문 시각 유지)
		assertThat(response.orderedAt()).isEqualTo(TODAY.atTime(9, 0));
		// 새 주문은 '재료'로만 쓰이고 저장되지 않는다
		verify(orderRepository, never()).save(any(Order.class));
	}

	@Test
	void merged_order_keeps_price_snapshot_of_existing_item() {
		Order existing = Order.create(EMAIL, ADDRESS, "06234", TODAY.atTime(9, 0), TODAY);
		existing.add_order_item(colombia, 1);                       // 주문 당시 5000원
		colombia.update_info("Colombia Narino", 9000, null, Origin.COLOMBIA, null); // 이후 가격 인상
		when(orderRepository.find_merge_targets_when_new_order(any(), any(), any(), any()))
			.thenReturn(List.of(existing));
		OrderService service = service_at(TODAY.atTime(11, 0));

		OrderCreateResponse response = service.create_order(request(ADDRESS, item(1L, 1)));

		assertThat(response.items()).singleElement()
			.satisfies(item -> {
				assertThat(item.quantity()).isEqualTo(2);
				assertThat(item.orderPrice()).isEqualTo(5000);
			});
	}

	@Test
	void trims_address_before_saving_and_merge_lookup() {
		OrderService service = service_at(TODAY.atTime(10, 0));

		OrderCreateResponse response = service.create_order(request("  " + ADDRESS + "  ", item(1L, 1)));

		assertThat(response.address()).isEqualTo(ADDRESS);
		verify(orderRepository).find_merge_targets_when_new_order(eq(EMAIL), eq(TODAY), eq(ADDRESS),
			eq(OrderStatus.ORDERED));
	}

	// ===== 요청 안의 중복 상품 =====

	@Test
	void sums_duplicate_products_in_request_and_looks_up_each_product_once() {
		OrderService service = service_at(TODAY.atTime(10, 0));

		OrderCreateResponse response = service.create_order(request(ADDRESS, item(1L, 2), item(1L, 3)));

		assertThat(response.items()).singleElement()
			.satisfies(item -> {
				assertThat(item.productId()).isEqualTo(1L);
				assertThat(item.quantity()).isEqualTo(5);
			});
		verify(productRepository, times(1)).findByIdAndIsDeletedFalse(1L);
	}

	@Test
	void keeps_request_order_of_products() {
		OrderService service = service_at(TODAY.atTime(10, 0));

		OrderCreateResponse response = service.create_order(
			request(ADDRESS, item(3L, 1), item(1L, 1), item(2L, 1), item(3L, 1)));

		assertThat(response.items()).extracting(OrderItemResponse::productId).containsExactly(3L, 1L, 2L);
	}

	// ===== 상품 검증 =====

	@Test
	void missing_or_deleted_product_throws_product_not_found_and_saves_nothing() {
		// 💡 findByIdAndIsDeletedFalse 는 없는 상품과 삭제된 상품 모두 빈 Optional 을 돌려준다
		when(productRepository.findByIdAndIsDeletedFalse(anyLong())).thenReturn(Optional.empty());
		OrderService service = service_at(TODAY.atTime(10, 0));

		assertThatThrownBy(() -> service.create_order(request(ADDRESS, item(999L, 1))))
			.isInstanceOf(BusinessException.class)
			.extracting(exception -> ((BusinessException) exception).getErrorCode())
			.isEqualTo(ErrorCode.PRODUCT_NOT_FOUND);

		verify(orderRepository, never()).save(any(Order.class));
		verify(orderRepository, never()).find_merge_targets_when_new_order(any(), any(), any(), any());
		verify(eventPublisher, never()).publishEvent(any(Object.class));
	}

	// ===== 주문 접수 알림 이벤트 =====

	@Test
	void new_order_publishes_one_accepted_event_without_personal_data() {
		OrderService service = service_at(TODAY.atTime(10, 0));

		service.create_order(request(ADDRESS, item(1L, 2), item(2L, 1)));

		ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
		verify(eventPublisher, times(1)).publishEvent(captor.capture());
		assertThat(captor.getValue()).isInstanceOfSatisfying(OrderAcceptedEvent.class, event -> {
			assertThat(event.eventId()).isNotBlank();
			assertThat(event.merged()).isFalse();
			assertThat(event.acceptedAt()).isEqualTo(TODAY.atTime(10, 0));
			assertThat(event.deliveryDate()).isEqualTo(TODAY);
			assertThat(event.addedQuantity()).isEqualTo(3);
			assertThat(event.orderTotalQuantity()).isEqualTo(3);
			assertThat(event.addedAmount()).isEqualTo(5000L * 2 + 6000L);
			assertThat(event.orderTotalAmount()).isEqualTo(5000L * 2 + 6000L);
			assertThat(event.toString()).doesNotContain(EMAIL).doesNotContain(ADDRESS).doesNotContain("06234");
		});
	}

	@Test
	void merged_order_publishes_one_event_with_added_and_total_values_separated() {
		Order existing = Order.create(EMAIL, ADDRESS, "06234", TODAY.atTime(9, 0), TODAY);
		ReflectionTestUtils.setField(existing, "id", 7L);
		existing.add_order_item(colombia, 1);                       // 주문 당시 5000원
		colombia.update_info("Colombia Narino", 9000, null, Origin.COLOMBIA, null); // 이후 가격 인상
		when(orderRepository.find_merge_targets_when_new_order(any(), any(), any(), any()))
			.thenReturn(List.of(existing));
		OrderService service = service_at(TODAY.atTime(11, 0));

		service.create_order(request(ADDRESS, item(1L, 1), item(2L, 2)));

		ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
		verify(eventPublisher, times(1)).publishEvent(captor.capture());
		assertThat(captor.getValue()).isInstanceOfSatisfying(OrderAcceptedEvent.class, event -> {
			assertThat(event.orderId()).isEqualTo(7L);
			assertThat(event.merged()).isTrue();
			// 이번 접수 시각 (기존 주문 시각 9시가 아님)
			assertThat(event.acceptedAt()).isEqualTo(TODAY.atTime(11, 0));
			// 이번 추가분: 콜롬비아 1개는 기존 단가 5000원 유지, 브라질 2개 6000원
			assertThat(event.addedQuantity()).isEqualTo(3);
			assertThat(event.addedAmount()).isEqualTo(5000L + 6000L * 2);
			// 병합 후 누적
			assertThat(event.orderTotalQuantity()).isEqualTo(4);
			assertThat(event.orderTotalAmount()).isEqualTo(5000L * 2 + 6000L * 2);
		});
	}

	// ===== 도우미 =====

	private OrderService service_at(LocalDateTime now) {
		Clock clock = Clock.fixed(now.atZone(SEOUL).toInstant(), SEOUL);
		return new OrderService(orderRepository, productRepository, new DeliveryDateCalculator(), clock, eventPublisher);
	}

	/** 지금까지 save 된 주문 중 마지막 것을 꺼낸다. (Mock 이라 DB 대신 넘겨받은 객체를 그대로 확인) */
	private Order captured_saved_order() {
		ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
		verify(orderRepository, atLeastOnce()).save(captor.capture());
		return captor.getValue();
	}

	private static OrderCreateRequest request(String address, OrderItemRequest... items) {
		return new OrderCreateRequest(EMAIL, address, "06234", List.of(items));
	}

	private static OrderItemRequest item(Long productId, int quantity) {
		return new OrderItemRequest(productId, quantity);
	}

	/** DB 없이 쓰는 상품. 병합 로직이 상품 id 로 비교하므로 id 를 직접 넣어준다. */
	private static Product product(Long id, String name, int price) {
		Product product = Product.create(name, price, null, Origin.COLOMBIA, null);
		ReflectionTestUtils.setField(product, "id", id);
		return product;
	}

}
