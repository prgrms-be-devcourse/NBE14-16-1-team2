package com.cafe.beanorder.order.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;


public record OrderItemRequest(
        @NotNull(message = "상품 ID가 필요합니다.")
        Long productId,

        @Min(value = 1, message = "수량은 1개 이상이어야 합니다.")
        int quantity
) {
}


