package com.cafe.beanorder.order.entity;

import com.cafe.beanorder.global.error.BusinessException;
import com.cafe.beanorder.global.error.ErrorCode;
import com.cafe.beanorder.product.entity.Origin;
import com.cafe.beanorder.product.entity.Product;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderQuantityTest {

    private Product product() {
        Product product = Product.create("원두", 5000, null, Origin.COLOMBIA, null);
        ReflectionTestUtils.setField(product, "id", 1L);
        return product;
    }

    private Order order() {
        LocalDate today = LocalDate.of(2026, 12, 3);
        return Order.create("test@example.com", "서울", "99999", today.atTime(10, 0), today);
    }

    @Test
    void quantity_boundaries_are_enforced_for_new_items() {
        Product product = product();
        assertThat(order().add_order_item(product, 999).getQuantity()).isEqualTo(999);
        for (int quantity : new int[] {0, -1, 1000, Integer.MAX_VALUE}) {
            assertThatThrownBy(() -> order().add_order_item(product, quantity))
                    .isInstanceOf(BusinessException.class)
                    .extracting(error -> ((BusinessException) error).getErrorCode())
                    .isEqualTo(ErrorCode.INVALID_INPUT);
        }
    }

    @Test
    void merge_allows_999_but_rejects_1000_without_changing_existing_quantity() {
        Product product = product();
        Order existing = order();
        existing.add_order_item(product, 998);
        Order incoming = order();
        incoming.add_order_item(product, 1);
        existing.merge_from(incoming);
        assertThat(existing.getOrderItems().getFirst().getQuantity()).isEqualTo(999);

        assertThatThrownBy(() -> existing.merge_from(incoming))
                .isInstanceOf(BusinessException.class).hasMessageContaining("999");
        assertThat(existing.getOrderItems().getFirst().getQuantity()).isEqualTo(999);
    }

    @Test
    void legacy_max_int_quantity_is_rejected_before_integer_overflow() {
        Product product = product();
        Order existing = order();
        OrderItem item = existing.add_order_item(product, 1);
        ReflectionTestUtils.setField(item, "quantity", Integer.MAX_VALUE);
        Order incoming = order();
        incoming.add_order_item(product, 1);

        assertThatThrownBy(() -> existing.merge_from(incoming))
                .isInstanceOf(BusinessException.class).hasMessageContaining("999");
        assertThat(item.getQuantity()).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void administrator_quantity_changes_also_enforce_limit() {
        OrderItem item = order().add_order_item(product(), 1);
        item.change_quantity(999);
        assertThatThrownBy(() -> item.change_quantity(1000))
                .isInstanceOf(BusinessException.class).hasMessageContaining("999");
        assertThat(item.getQuantity()).isEqualTo(999);
    }
}
