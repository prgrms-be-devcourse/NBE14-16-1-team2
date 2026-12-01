package com.cafe.beanorder.order.controller;

import com.cafe.beanorder.order.dto.request.OrderCreateRequest;
import com.cafe.beanorder.order.dto.response.OrderCreateResponse;
import com.cafe.beanorder.order.service.OrderService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 고객 주문 API. 인증 없이 호출할 수 있다. */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    /** 주문 생성 → 201. 같은 이메일·배송일·주소의 ORDERED 주문이 있으면 병합(merged=true) */
    @PostMapping
    public ResponseEntity<OrderCreateResponse> create_order(@Valid @RequestBody OrderCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orderService.create_order(request));
    }

}