# API 안내

[README로 돌아가기](../README.md)

현재 `dev`의 컨트롤러·DTO 기준입니다. 아래 표는 코드에서 제공하는 API를 정리한 것으로, 과거 명세의 미확정·템플릿 예시를 대체합니다.

## 엔드포인트

관리자 로그인 외 `/api/admin/**` 요청에는 `Authorization: Bearer {token}` 헤더가 필요합니다.

| 구분 | 기능 | Method | 경로 | 성공 |
|---|---|---|---|---|
| 인증 | 관리자 로그인 | POST | `/api/admin/login` | 200 |
| 고객 상품 | 상품 목록 | GET | `/api/products` | 200 |
| 고객 상품 | 상품 상세 | GET | `/api/products/{productId}` | 200 |
| 관리자 상품 | 삭제 상품 포함 목록 | GET | `/api/admin/products` | 200 |
| 관리자 상품 | 삭제 상품 포함 상세 | GET | `/api/admin/products/{productId}` | 200 |
| 관리자 상품 | 등록 | POST | `/api/admin/products` | 201 |
| 관리자 상품 | 전체 수정 | PUT | `/api/admin/products/{productId}` | 200 |
| 관리자 상품 | 논리 삭제 | DELETE | `/api/admin/products/{productId}` | 204 |
| 고객 주문 | 생성·기존 주문에 병합 | POST | `/api/orders` | 201 |
| 관리자 주문 | 검색·페이지 조회 | GET | `/api/admin/orders` | 200 |
| 관리자 주문 | 상세 조회 | GET | `/api/admin/orders/{orderId}` | 200 |
| 관리자 주문 | 주소·우편번호·상품 목록 수정 | PUT | `/api/admin/orders/{orderId}` | 200 |
| 관리자 주문 | 전체 취소 | PUT | `/api/admin/orders/{orderId}/status` | 200 |
| 관리자 주문 | 실제 삭제 | DELETE | `/api/admin/orders/{orderId}` | 204 |
| 통계 | 기간 요약 | GET | `/api/admin/stats/summary` | 200 |
| 통계 | 일별 매출 | GET | `/api/admin/stats/daily-sales` | 200 |
| 통계 | 월별 매출 | GET | `/api/admin/stats/monthly-sales` | 200 |
| 통계 | 많이 팔린 원두 | GET | `/api/admin/stats/top-products` | 200 |
| 알림 | SSE 스트림 연결 | GET | `/api/admin/notifications/stream` | 200 |

## 응답·인증

- 성공은 `success`·`data` 래퍼 없이 DTO나 목록을 반환합니다. 삭제 성공은 204 빈 본문입니다.
- 실패는 HTTP 상태 코드와 아래 JSON 형식으로 반환합니다.
- SSE 성공 응답은 JSON 목록이 아닌 `text/event-stream`입니다. 상세 이벤트 형식은 [알림 문서](order-notifications.md)를 참고하세요.

```json
{
  "code": "PRODUCT_NOT_FOUND",
  "message": "상품을 찾을 수 없습니다."
}
```

로그인 요청은 `{"password":"..."}`, 성공 응답은 `{"token":"..."}`입니다. 비밀번호를 trim하지 않고 비교합니다. 토큰은 JWT가 아닌 서버 메모리 기반 불투명 토큰이며 기본 유효 시간은 1시간입니다.

로그아웃 API는 없습니다. 프론트가 토큰을 삭제하면 해당 탭에서 로그아웃되지만 서버 토큰은 만료까지 유효합니다. 서버가 재시작하면 기존 토큰은 무효가 됩니다.

## 상품

등록·수정은 같은 요청 구조를 사용합니다. `PUT`은 전체 교체이며 선택 필드를 생략하면 `null`로 저장합니다.

| 필드 | 타입 | 검증 |
|---|---|---|
| `productName` | string | 필수, 공백 불가, 100자 이하 |
| `price` | integer | 필수, 1 이상 |
| `description` | string | 선택 |
| `origin` | string | 필수, `COLOMBIA`·`BRAZIL`·`ETHIOPIA`·`OTHER` |
| `imagePath` | string | 선택, 255자 이하 |

고객 응답은 `productId`, `productName`, `price`, `description`, `origin`, `imagePath`입니다. 관리자 응답에는 `isDeleted`, `createdAt`, `updatedAt`이 추가됩니다. 목록은 ID 오름차순이며 상품 목록 자체는 페이지를 나누지 않습니다.

삭제된 상품은 고객에게 숨깁니다. 관리자는 조회할 수 있으나 수정·재삭제는 404로 처리합니다.

## 주문 생성

`POST /api/orders` — 관리자 인증 없이 호출합니다.

```json
{
  "email": "customer@example.com",
  "address": "서울시 강남구 테헤란로 1",
  "zipcode": "06234",
  "items": [{ "productId": 1, "quantity": 2 }]
}
```

| 필드 | 검증 |
|---|---|
| `email` | 필수, 이메일 형식, 255자 이하 |
| `address` | 필수, 공백 불가, 255자 이하 |
| `zipcode` | 필수, 숫자 5자리 문자열 |
| `items` | 1개 이상. 각 항목은 상품 ID 필수·수량 1 이상 |

응답에는 주문 기본 정보, `items`, `totalPrice`, `merged`를 포함합니다. 기존 주문에 병합되면 `merged: true`와 남은 주문 ID를 반환합니다. 배송·병합·스냅샷 기준은 [설계 문서](architecture.md)를 참고하세요.

## 주문 검색·페이지네이션

```http
GET /api/admin/orders?status=ORDERED&email=kim&address=마포&page=0&size=10
```

| 파라미터 | 기본값·의미 |
|---|---|
| `status` | 선택. `ORDERED`, `SHIPPING`, `DELIVERED`, `CANCELLED` |
| `email`, `address` | 선택. 대소문자 구분 없이 일부 일치 검색 |
| `deliveryDateFrom`, `deliveryDateTo` | 선택. `yyyy-MM-dd`, 배송 예정일 범위 검색 |
| `page` | 기본 0, 0부터 시작 |
| `size` | 기본 10, 1~50 |

최신 주문 시각·주문 ID 내림차순으로 정렬합니다. 응답은 배열이 아닌 아래 페이지 객체입니다.

```json
{
  "content": [],
  "page": 0,
  "size": 10,
  "totalElements": 0,
  "totalPages": 0
}
```

`/api/admin/orders/1`의 `1`은 페이지가 아니라 주문 ID입니다. 알림의 주문 상세는 이 개별 조회 API를 사용하므로 목록의 현재 검색 조건·페이지에 영향을 받지 않습니다.

수정 요청은 `address`, `zipcode`, `items`를 전달합니다. 수동 상태 변경 요청은 `{"status":"CANCELLED"}`만 허용합니다. 수정·취소는 `ORDERED`에서만 가능하며, 실제 삭제는 모든 상태에서 가능합니다.

## 통계

| API | 파라미터 | 응답 요약 |
|---|---|---|
| `/summary` | `from`, `to` | 총액·주문 수·평균 주문 금액·수량·상태별 개수·오늘 배송 예정 |
| `/daily-sales` | `from`, `to` | 날짜별 주문 수·금액. 주문 없는 날은 0 |
| `/monthly-sales` | `year` | 1~12월 주문 수·금액. 기본 올해, 2000~2100 |
| `/top-products` | `from`, `to`, `limit` | 상품별 수량·금액·순위. 기본 3개, 1~10 |

위 경로에는 `/api/admin/stats` 접두사를 붙입니다. 기간은 두 날짜를 포함하며 기본 최근 30일, 최대 366일입니다. 금액 집계는 취소 주문을 제외한 주문 당시 단가 기준입니다. 상태별 개수에는 취소도 포함합니다.

## 주요 오류

| HTTP | 코드 | 상황 |
|---|---|---|
| 400 | `INVALID_INPUT` | 검증 실패, 잘못된 JSON·날짜·enum·페이지 범위 |
| 401 | `UNAUTHORIZED` | 관리자 토큰 누락·형식 오류·만료, 로그인 실패 |
| 404 | `PRODUCT_NOT_FOUND` | 없는 상품·고객에게 숨긴 상품·삭제 상품 수정 |
| 404 | `ORDER_NOT_FOUND` | 없는 주문 |
| 404 | `RESOURCE_NOT_FOUND` | 없는 API 경로 |
| 409 | `ORDER_STATUS_CONFLICT` | 허용하지 않는 상태에서 수정·취소 |
| 503 | `NOTIFICATION_CONNECTION_LIMIT` | SSE 동시 연결 상한 초과 |
| 503 | `NOTIFICATION_UNAVAILABLE` | 서버 종료 중 SSE 연결 요청 |

전체 코드는 [ErrorCode.java](../backend/src/main/java/com/cafe/beanorder/global/error/ErrorCode.java), 요청·응답 필드는 각 도메인의 DTO를 기준으로 확인합니다.
