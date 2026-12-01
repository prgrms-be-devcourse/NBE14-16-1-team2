# 백엔드 패키지 구조

[README로 돌아가기](../README.md)

패키지 정리는 기능·API·DB 스키마를 바꾸지 않고 같은 도메인 안의 파일을 역할별로 구분하는 작업입니다. 테스트도 운영 코드와 같은 역할에 배치합니다.

## 상품

```text
product/
├── controller/    ProductController, AdminProductController
├── service/       ProductService
├── repository/    ProductRepository
├── entity/        Product, Origin
├── dto/
│   ├── request/   ProductRequest
│   └── response/  ProductResponse, AdminProductResponse
└── initializer/   ProductDataInitializer
```

## 주문

```text
order/
├── controller/    OrderController, AdminOrderController
├── service/       OrderService, AdminOrderService, DeliveryDateCalculator
├── repository/    OrderRepository
├── entity/        Order, OrderItem, OrderStatus
├── dto/
│   ├── request/   OrderCreateRequest, OrderUpdateRequest,
│   │              OrderItemRequest, OrderStatusRequest
│   └── response/  OrderCreateResponse, OrderResponse, OrderItemResponse,
│                  OrderPageResponse, OrderStatusResponse
└── scheduler/     OrderStatusScheduler
```

## 통계

```text
stats/
├── controller/    AdminStatsController
├── service/       StatsService
├── repository/
│   ├── StatsRepository
│   └── projection/ SalesTotal, StatusCount, ProductSalesRow
└── dto/response/  SalesSummaryResponse, DailySalesResponse,
                  MonthlySalesResponse, TopProductResponse
```

`projection`은 DB 집계 결과이고 `dto.response`는 HTTP 응답입니다. JPQL `select new`의 전체 클래스 경로도 함께 수정합니다. 서비스와 응답 DTO가 다른 패키지이므로 `DailySalesResponse.empty`, `MonthlySalesResponse.empty`, `TopProductResponse.of`는 `public static`으로 둡니다.

## 관리자 인증

```text
admin/
├── controller/    AdminLoginController
├── service/       AdminAuthService
├── config/        AdminAuthConfig, AdminAuthProperties
├── token/         AdminTokenStore
└── dto/
    ├── request/   AdminLoginRequest, StrictStringDeserializer
    └── response/  AdminLoginResponse
```

`StrictStringDeserializer`는 로그인 요청의 보조 클래스이므로 같은 패키지에서 package-private 접근을 유지합니다. 토큰 저장소는 JPA Repository가 아니므로 `repository` 대신 `token`에 둡니다.

## 유지하는 구조

- `notification`: 기존 `sse`·`discord` 구분 유지
- `global`: 기존 `config`·`error`·`security` 구분 유지
- 프론트: 기존 `pages`·`components`·`api`·`auth`·`layouts` 구분 유지
- 클래스 이름·API 주소·JSON 필드·JPA 엔티티 이름·테이블 매핑 유지
- 호출 메서드와 검증·트랜잭션·인증·알림 정책 유지

단순히 폴더를 옮겨도 import, package-private 접근, JPQL 생성자 경로가 영향을 받습니다. 오래된 클래스가 남아 문제를 숨기지 않도록 `backend`에서 `gradlew clean build`로 검증합니다.
