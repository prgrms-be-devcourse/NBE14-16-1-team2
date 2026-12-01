package com.cafe.beanorder.order.controller;

import com.cafe.beanorder.order.dto.request.OrderStatusRequest;
import com.cafe.beanorder.order.dto.request.OrderUpdateRequest;
import com.cafe.beanorder.order.dto.response.OrderPageResponse;
import com.cafe.beanorder.order.dto.response.OrderResponse;
import com.cafe.beanorder.order.dto.response.OrderStatusResponse;
import com.cafe.beanorder.order.entity.OrderStatus;
import com.cafe.beanorder.order.service.AdminOrderService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/orders")
public class AdminOrderController {

    private final AdminOrderService adminOrderService;

    // GET /api/admin/orders?status=ORDERED&email=kim&address=마포&deliveryDateFrom=2026-11-27&deliveryDateTo=2026-11-30&page=0&size=10
    // 검색 조건은 모두 선택, page는 0부터, size는 1~50 (안 보내면 첫 페이지 10개)
    @GetMapping
    public OrderPageResponse get_orders(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String address,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate deliveryDateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate deliveryDateTo,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return adminOrderService.get_orders(status, email, address, deliveryDateFrom, deliveryDateTo, page, size);
    }

    // GET /api/admin/orders/12
    @GetMapping("/{orderId}")
    public OrderResponse get_order(@PathVariable Long orderId) {
        return adminOrderService.get_order(orderId);
    }

    // PUT /api/admin/orders/12  body: {"address":..., "zipcode":..., "items":[{"productId":1,"quantity":3}]}
    @PutMapping("/{orderId}")
    public OrderResponse update_order(@PathVariable Long orderId,
                                      @Valid @RequestBody OrderUpdateRequest request) {
        return adminOrderService.update_order(orderId, request);
    }

    // PUT /api/admin/orders/12/status  body: {"status":"CANCELLED"}
    @PutMapping("/{orderId}/status")
    public OrderStatusResponse change_status(@PathVariable Long orderId,
                                             @Valid @RequestBody OrderStatusRequest request) {
        return adminOrderService.change_status(orderId, request);
    }

    // DELETE /api/admin/orders/12 → 204
    @DeleteMapping("/{orderId}")
    public ResponseEntity<Void> delete_order(@PathVariable Long orderId) {
        adminOrderService.delete_order(orderId);
        return ResponseEntity.noContent().build();
    }

}
