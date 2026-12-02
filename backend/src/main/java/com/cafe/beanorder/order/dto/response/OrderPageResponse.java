package com.cafe.beanorder.order.dto.response;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * 관리자 주문 목록 한 페이지 응답.
 * Spring의 Page를 그대로 내보내면 칸이 많고 버전에 따라 모양이 바뀔 수 있어, 필요한 칸만 담는다.
 */
public record OrderPageResponse(
        List<OrderResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    public static OrderPageResponse of(List<OrderResponse> content, Page<?> page) {
        return new OrderPageResponse(content, page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages());
    }

}