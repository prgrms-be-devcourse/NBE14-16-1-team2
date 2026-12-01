package com.cafe.beanorder.order.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.cafe.beanorder.global.error.BusinessException;
import com.cafe.beanorder.global.error.ErrorCode;
import com.cafe.beanorder.product.entity.Origin;
import com.cafe.beanorder.product.entity.Product;

/**
 * 주문 병합(Order.merge_from) 도메인 단위 테스트.
 * Spring·DB·Mock 없이 엔티티 객체만 직접 만들어 병합 규칙 자체를 검증한다.
 * (어떤 주문끼리 병합할지 고르는 일은 OrderService·OrderRepository 가 맡고, 여기서는 "합치는 방법"만 본다)
 */
class OrderMergeTest {

	private static final LocalDate DELIVERY_DATE = LocalDate.of(2026, 11, 30);
	private static final String EMAIL = "coffee@example.com";
	private static final String ADDRESS = "서울시 강남구 테헤란로 1";

	private Product colombia;
	private Product brazil;

	@BeforeEach
	void set_up() {
		colombia = product(1L, "Colombia Narino", 5000);
		brazil = product(2L, "Brazil Serra Do Caparao", 6000);
	}

	@Test
	void same_product_adds_quantity_into_existing_line() {
		Order existing = order_at(9, 0);
		existing.add_order_item(colombia, 2);
		Order incoming = order_at(11, 0);
		incoming.add_order_item(colombia, 3);

		existing.merge_from(incoming);

		// 줄이 늘지 않고 수량만 2 + 3 = 5
		assertThat(existing.getOrderItems())
			.extracting(item -> item.getProduct().getId(), OrderItem::getQuantity)
			.containsExactly(tuple(1L, 5));
	}

	@Test
	void new_product_is_added_as_new_line_with_its_snapshot() {
		Order existing = order_at(9, 0);
		existing.add_order_item(colombia, 1);
		Order incoming = order_at(11, 0);
		incoming.add_order_item(brazil, 2);

		existing.merge_from(incoming);

		assertThat(existing.getOrderItems())
			.extracting(item -> item.getProduct().getId(), OrderItem::getProductName, OrderItem::getOrderPrice,
				OrderItem::getQuantity)
			.containsExactly(
				tuple(1L, "Colombia Narino", 5000, 1),
				tuple(2L, "Brazil Serra Do Caparao", 6000, 2));
		// 💡 새 줄은 들어온 주문이 아니라 기존 주문(existing) 소속으로 복사된다
		assertThat(existing.getOrderItems().get(1).getOrder()).isSameAs(existing);
	}

	@Test
	void same_product_keeps_price_snapshot_of_existing_line_even_if_price_changed() {
		Order existing = order_at(9, 0);
		existing.add_order_item(colombia, 1);                                    // 주문 당시 5000원
		colombia.update_info("Colombia Narino", 9000, null, Origin.COLOMBIA, null); // 그 뒤 9000원으로 인상
		Order incoming = order_at(11, 0);
		incoming.add_order_item(colombia, 1);                                    // 새 주문은 9000원 스냅샷

		existing.merge_from(incoming);

		// 기존 줄의 단가(5000원)를 유지하고 수량만 합친다
		assertThat(existing.getOrderItems()).singleElement()
			.satisfies(item -> {
				assertThat(item.getOrderPrice()).isEqualTo(5000);
				assertThat(item.getQuantity()).isEqualTo(2);
			});
		assertThat(existing.calculate_total_amount()).isEqualTo(5000L * 2);
	}

	@Test
	void total_amount_is_recalculated_from_merged_lines() {
		Order existing = order_at(9, 0);
		existing.add_order_item(colombia, 2);   // 5000 × 2
		Order incoming = order_at(11, 0);
		incoming.add_order_item(colombia, 1);   // → 5000 × 3
		incoming.add_order_item(brazil, 2);     // 6000 × 2

		existing.merge_from(incoming);

		assertThat(existing.calculate_total_amount()).isEqualTo(5000L * 3 + 6000L * 2);
	}

	@Test
	void merge_keeps_existing_order_info() {
		Order existing = order_at(9, 0);
		existing.add_order_item(colombia, 1);
		Order incoming = order_at(11, 0);
		incoming.add_order_item(brazil, 1);

		existing.merge_from(incoming);

		// 병합 결과는 먼저 들어온 주문 기준: 주문 시각·배송일·상태가 그대로다
		assertThat(existing.getOrderedAt()).isEqualTo(DELIVERY_DATE.atTime(9, 0));
		assertThat(existing.getDeliveryDate()).isEqualTo(DELIVERY_DATE);
		assertThat(existing.getStatus()).isEqualTo(OrderStatus.ORDERED);
	}

	@Test
	void cannot_merge_into_cancelled_order() {
		Order cancelled = order_at(9, 0);
		cancelled.add_order_item(colombia, 1);
		cancelled.cancel();
		Order incoming = order_at(11, 0);
		incoming.add_order_item(colombia, 1);

		assertThatThrownBy(() -> cancelled.merge_from(incoming))
			.isInstanceOf(BusinessException.class)
			.extracting(exception -> ((BusinessException) exception).getErrorCode())
			.isEqualTo(ErrorCode.ORDER_STATUS_CONFLICT);
		// 실패하면 아무것도 바뀌지 않는다
		assertThat(cancelled.getOrderItems()).singleElement()
			.extracting(OrderItem::getQuantity).isEqualTo(1);
	}

	// ===== 도우미 =====

	private static Order order_at(int hour, int minute) {
		LocalDateTime orderedAt = DELIVERY_DATE.atTime(hour, minute);
		return Order.create(EMAIL, ADDRESS, "06234", orderedAt, DELIVERY_DATE);
	}

	/** DB 없이 쓰는 상품. 병합은 상품 id 로 같은 상품인지 비교하므로 id 를 직접 넣어준다. */
	private static Product product(Long id, String name, int price) {
		Product product = Product.create(name, price, null, Origin.COLOMBIA, null);
		ReflectionTestUtils.setField(product, "id", id);
		return product;
	}
}
