package com.cafe.beanorder.order.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import com.cafe.beanorder.order.entity.OrderItem;


public record OrderItemRequest(
        @NotNull(message = "상품 ID가 필요합니다.")
        Long productId,

        @Min(value = 1, message = "수량은 1개 이상이어야 합니다.")
        @Max(value = OrderItem.MAX_QUANTITY, message = "상품별 수량은 999개 이하여야 합니다.")
        int quantity
) {
}


