package com.cafe.beanorder.order.dto.response;

import com.cafe.beanorder.order.entity.Order;
import com.cafe.beanorder.order.entity.OrderStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

// 주문 생성 응답. OrderResponse 필드 + merged
public record OrderCreateResponse(
        Long orderId,
        String email,
        String address,
        String zipcode,
        LocalDateTime orderedAt,
        LocalDate deliveryDate,
        OrderStatus status,
        boolean merged,
        long totalPrice,
        List<OrderItemResponse> items
) {

    public static OrderCreateResponse from(Order order, boolean merged) {
        return new OrderCreateResponse(
                order.getId(),
                order.getEmail(),
                order.getAddress(),
                order.getZipcode(),
                order.getOrderedAt(),
                order.getDeliveryDate(),
                order.getStatus(),
                merged,
                order.calculate_total_amount(),
                order.getOrderItems().stream()
                        .map(OrderItemResponse::from)
                        .toList()
        );
    }
}