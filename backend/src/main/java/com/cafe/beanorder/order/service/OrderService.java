package com.cafe.beanorder.order.service;

import com.cafe.beanorder.order.dto.request.OrderCreateRequest;
import com.cafe.beanorder.order.dto.request.OrderItemRequest;
import com.cafe.beanorder.order.dto.response.OrderCreateResponse;
import com.cafe.beanorder.order.entity.Order;
import com.cafe.beanorder.order.entity.OrderItem;
import com.cafe.beanorder.order.entity.OrderStatus;
import com.cafe.beanorder.order.repository.OrderRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

import com.cafe.beanorder.global.error.BusinessException;
import com.cafe.beanorder.global.error.ErrorCode;
import com.cafe.beanorder.notification.OrderAcceptedEvent;
import com.cafe.beanorder.product.entity.Product;
import com.cafe.beanorder.product.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository; // 상품 조회용
    private final DeliveryDateCalculator deliveryDateCalculator;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher; // 주문 접수 알림 이벤트 발행

    private Map<Long, Product> find_orderable_products(List<OrderItemRequest> items){
        // OrderItemRequest의 리스트로 받은 주문 가능한 상품들을 찾아 productId -> product 맵으로 돌려줌
        // 없는 상품이거나 삭제된 상품이면 Product_Not_Found 반환
        Map <Long, Product> products = new HashMap<>();

        for (OrderItemRequest item : items){
            Long productId = item.productId();
            if(products.containsKey(productId)) continue;

            Product product =
                    productRepository.findByIdAndIsDeletedFalse(productId)
                            .orElseThrow(() -> new BusinessException(
                                    ErrorCode.PRODUCT_NOT_FOUND,
                                    "상품을 찾을 수 없습니다. productId=" + productId));

            products.put(productId, product);
        }

        return products;

    }
    /**
     * 요청 안에서 같은 productId가 여러 줄이면 수량을 더해 한 줄로 합친다.
     * 예) [{1, 2}, {1, 3}, {2, 1}] → [{1, 5}, {2, 1}]
     */

    private List<OrderItemRequest> merge_products_by_id(List<OrderItemRequest> items){
        // LinkedHashMap: 요청에 들어온 상품 순서를 그대로 유지한다
        Map<Long, Integer> quantities = new LinkedHashMap<>();

        for (OrderItemRequest item : items){
            quantities.merge(item.productId(), OrderItem.validate_quantity(item.quantity()),
                    (existing, added) -> OrderItem.validate_quantity((long) existing + added));
        }

        List<OrderItemRequest> result = new ArrayList<>();

        for (Map.Entry<Long, Integer> entry : quantities.entrySet()){
            result.add(new OrderItemRequest(entry.getKey(), entry.getValue()));
        }

        return result;
    }

    // 주문 생성 메서드 (같은 이메일, 배송일, 주소의 ordered 주문이 있으면 그 주문에 병합한다)
    @Transactional
    public OrderCreateResponse create_order(OrderCreateRequest request){
        // 1. 현재 시각
        LocalDateTime now = LocalDateTime.now(clock);

        // 2. 배송일 계산
        LocalDate deliveryDate = deliveryDateCalculator.calculate_date(now);

        // 3. 주소 trim
        String address = request.address().trim();

        // 4. 요청 안의 중복 상품 합치기
        List<OrderItemRequest> items = merge_products_by_id(request.items());

        // 5. 상품 조회
        Map<Long, Product> products = find_orderable_products(items);

        // 6. 새 주문 만들기
        Order newOrder = build_order(request, address,now, deliveryDate, items, products);

        // 7. 병합 대상 찾기
        List<Order> mergeTargets = orderRepository.find_merge_targets_when_new_order(
                request.email(), deliveryDate, address, OrderStatus.ORDERED);

        boolean merged = !mergeTargets.isEmpty();
        Order result;

        // 알림용: 병합 전 기존 주문의 누적 값 (새 주문이면 0)
        long previousTotalAmount = 0;
        int previousTotalQuantity = 0;

        if(merged) {
            result = mergeTargets.get(0);
            previousTotalAmount = result.calculate_total_amount();
            previousTotalQuantity = total_quantity_of(result);
            result.merge_from(newOrder);
        }else{
            result = orderRepository.save(newOrder);
        }

        // DB에 바로 반영
        orderRepository.flush();

        OrderCreateResponse response = OrderCreateResponse.from(result, merged);

        // 주문 접수 알림 이벤트 (요청당 1개). 실제 알림은 트랜잭션 커밋 후에만 처리된다. (OrderNotificationListener)
        long orderTotalAmount = result.calculate_total_amount();
        int orderTotalQuantity = total_quantity_of(result);
        eventPublisher.publishEvent(new OrderAcceptedEvent(UUID.randomUUID().toString(), result.getId(), now, merged,
                deliveryDate, orderTotalQuantity - previousTotalQuantity, orderTotalAmount - previousTotalAmount,
                orderTotalQuantity, orderTotalAmount));

        return response;

    }

    private static int total_quantity_of(Order order) {
        return order.getOrderItems().stream().mapToInt(OrderItem::getQuantity).sum();
    }

    // 저장하지 않은 새 주문을 만들고 상품을 담는다.
    private Order build_order(OrderCreateRequest request, String address, LocalDateTime orderedAt,
                              LocalDate deliveryDate, List<OrderItemRequest> items, Map<Long, Product> products) {
        Order order = Order.create(request.email(), address, request.zipcode(), orderedAt, deliveryDate);

        for (OrderItemRequest item : items) {
            order.add_order_item(products.get(item.productId()), item.quantity());
        }
        return order;
    }

}
