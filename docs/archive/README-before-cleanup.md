# README 정리 전 기록

> 2026-12-01 문서 정리 전 README를 보존한 기록입니다. 당시의 구현 상태·미확정 표시와 검증 결과를 포함하므로, 현재 안내는 [README](../../README.md)와 연결된 문서를 기준으로 확인하세요.

---

# ☕ 카페 원두 주문 서비스 (NBE14-16-1-team2)

회원가입 없이 이메일만으로 원두를 주문하고, 관리자가 상품과 주문·배송 상태를 관리하는 웹 서비스입니다.

> **현재 단계: 환경 세팅 완료 (초기 환경 구성, 공통 응답·예외 처리·CORS, 공통 엔티티) + 관리자 인증 백엔드 구현 (`feature/admin-auth`, 리뷰 전) + 상품 API 7개 머지 (PR #11, #16) + 고객·관리자 상품 화면 구현 (`feature/product-ui`, 리뷰 전)**
> 이 문서의 비즈니스 규칙·ERD·API 목록은 **후속 개발 기준**입니다. 상품 API 7개는 머지됐고(PR #11, #16), 고객·관리자 상품 화면은 구현(리뷰 전)했으며, 주문 업무 API는 아직 구현되지 않았습니다.
> 지금까지 구현된 것은 [3. 주요 기능과 구현 현황](#3-주요-기능과-구현-현황)에서 ✅로 표시한 항목뿐입니다.

## 📌 목차

1. [프로젝트 소개](#1-프로젝트-소개)
2. [핵심 비즈니스 규칙](#2-핵심-비즈니스-규칙)
3. [주요 기능과 구현 현황](#3-주요-기능과-구현-현황)
4. [기술 스택](#4-기술-스택)
5. [시스템 구성](#5-시스템-구성)
6. [ERD 및 설계 의도](#6-erd-및-설계-의도)
7. [API·응답 정책](#7-api응답-정책)
8. [실제 프로젝트 구조](#8-실제-프로젝트-구조)
9. [팀 구성 및 역할](#9-팀-구성-및-역할)
10. [협업 규칙](#10-협업-규칙)
11. [일정](#11-일정)
12. [심화 과제](#12-심화-과제)
13. [실행·검증 방법](#13-실행검증-방법)
14. [남은 결정 사항](#14-남은-결정-사항)

---

## 1. 프로젝트 소개

| 항목 | 내용 |
|---|---|
| 서비스 | 카페 원두 온라인 주문 서비스 |
| 고객 | 회원가입 없이 이메일·주소·우편번호를 입력해 원두를 주문 |
| 관리자 | 원두 상품 등록·수정·삭제, 배송 그룹별 주문 확인 |
| 저장소 구성 | `backend/` (Spring Boot API 서버), `frontend/` (React SPA) |

> 문서 간 내용이 충돌하면 **최신 팀 확정 정책**을 우선합니다.

---

## 2. 핵심 비즈니스 규칙

> 아래 규칙은 팀 확정 정책이며 **아직 구현되지 않았습니다.** 미확정 부분은 [14. 남은 결정 사항](#14-남은-결정-사항)에 따로 적었습니다.

### 2-1. 고객 구분
- 회원가입·로그인 없이 **이메일**로 고객을 구분합니다.

### 2-2. 배송 그룹과 주문 병합
- 주문 시각(`ordered_at`)의 **오후 2시** 기준으로 배송 예정일(`delivery_date`)을 계산해 주문 시점에 저장합니다.
- 같은 고객(이메일)이 같은 배송 그룹에 넣은 주문은 병합 대상입니다.
- **주소가 다른 주문은 병합하지 않고 별도 주문**으로 저장합니다.
- 주소 비교는 **앞뒤 공백만 제거**한 뒤 글자가 같은지로 판단합니다. 주소 중간의 띄어쓰기 차이는 다른 주소로 보며, **우편번호는 비교하지 않습니다.**

### 2-3. 주문 상태와 배송 스케줄러

```
ORDERED ──(매일 14:30, 배송 예정일이 오늘 이하인 주문)──▶ SHIPPING ──(배송 시작일 다음 날 14:30)──▶ DELIVERED
   │
   └──▶ CANCELLED (ORDERED 상태에서만 전환 가능, 이후 상태 변경 없음)
```

| 상태 | 의미 | 전환 |
|---|---|---|
| `ORDERED` | 주문 접수 (기본값) | 주문 생성 시 |
| `SHIPPING` | 배송 중 | 매일 14:30 스케줄러가 `ORDERED`이면서 배송 예정일이 오늘 이하인 주문을 일괄 전환 (놓친 날 주문 포함)|
| `DELIVERED` | 배송 완료 | 배송 시작일 **다음 날 14:30** 스케줄러가 일괄 전환 |
| `CANCELLED` | 주문 취소 | `ORDERED` 상태에서만 가능 |
- 서버 중단으로 14:30 실행을 놓치면, **다음 실행 때 밀린 주문까지 함께** 처리합니다. (배송 완료를 먼저, 배송 시작을 나중에 처리해 같은 실행에서 바로 완료되지 않음)

### 2-4. 취소 정책
- **고객의 주문 취소는 허용하지 않습니다.**
- **병합된 주문의 일부 상품만 취소하는 것은 허용하지 않습니다.**
- API 명세 기준 관리자의 수동 상태 변경은 **`ORDERED` → `CANCELLED`만** 가능합니다.
- API 명세 기준 관리자 주문 수정 대상은 **주소·우편번호·수량**입니다.
- 관리자의 주문 수정·취소는 **ORDERED 상태에서만** 가능합니다.
- 수정 시 기존 상품은 **주문 당시 단가를 유지**하고 수량만 바꾸며, 같은 상품이 여러 줄이면 수량을 합칩니다.
- 수정으로 **같은 이메일·배송일·주소**의 다른 주문이 생기면 기존 주문으로 **병합**합니다.
- 주문 삭제는 **실제 삭제**(주문 상세 포함)이며 모든 상태에서 허용합니다. 프론트에서 삭제 전 확인창을 띄웁니다.

### 2-5. 상품 삭제와 주문 스냅샷
- 상품은 행을 지우지 않고 `is_deleted` 플래그로 **논리 삭제**합니다.
- 주문 상세(`order_item`)에는 **주문 당시 상품명과 단가**를 복사해 저장합니다. 이후 상품 이름이나 가격이 바뀌어도 과거 주문 내역은 변하지 않습니다.

### 2-6. 시간 기준
- 모든 시간 계산은 **Asia/Seoul** 기준입니다. (백엔드 JVM 기본 시간대와 Hibernate JDBC 시간대를 Asia/Seoul로 설정해 둠)

---

## 3. 주요 기능과 구현 현황

상태: ✅ 완료(머지됨) · 🟨 구현·테스트 통과, 리뷰·머지 전 · ⬜ 예정

### 환경 세팅

| 항목 | 상태 |
|---|---|
| Spring Boot 프로젝트 생성 (Java 21, Gradle Wrapper) | ✅ |
| JPA + H2 연결 (local: 파일 DB, test: 인메모리 DB) | ✅ |
| 테스트 전용 엔티티로 JPA 저장·조회 통합 테스트 | ✅ |
| `product` / `order` / `global` 패키지 골격 | ✅ |
| React + Vite 프로젝트 생성 | ✅ |
| 기본 라우팅 (`/customer`, `/admin/products`, `/admin/orders`, `/` → `/customer`, 404) | ✅ |
| 공통 레이아웃·내비게이션 | ✅ |
| 공통 오류 응답(`code`/`message`)·공통 예외 처리 | ✅ |
| `/api/**` CORS 설정 | ✅ |
| 공통 엔티티 `Product`·`Order`·`OrderItem`, 상품 생성·수정일 JPA Auditing | ✅ |

### 고객 기능

| 기능 | 상태 |
|---|---|
| 원두 상품 목록·상세 조회 (삭제 상품 제외) | ✅ |
| 원두 상품 목록 화면 (React `/customer`, 상품 카드) | 🟨 |
| 이메일·주소·우편번호로 주문 생성 (`POST /api/orders`) | ✅ (PR #20) |
| 배송 그룹 계산(오후 2시 기준)과 주문 병합 | ✅ (PR #20, #19) |
| 장바구니·주문 화면 (React `/customer`, 담기·수량 변경·주문 폼·주문 결과) | 🟨 장바구니 PR #24, 주문 폼·결과는 리뷰 전 (`feature/order-create-front`) |

### 관리자 기능

| 기능 | 상태 |
|---|---|
| 상품 등록·수정·논리 삭제 | ✅ |
| 관리자용 상품 목록·상세 조회 (삭제 상품 포함, `isDeleted` 표시) | ✅ |
| local 실행 시 기본 상품 자동 등록 (상품 테이블이 비어 있을 때만) | ✅ |
| 관리자 상품 관리 화면 (React `/admin/products`, 목록·등록·수정·삭제) | 🟨 |
| 주문 목록 조회 (검색·페이지네이션) | 🟨 |
| 배송 상태 자동 전환 스케줄러 | 🟨 |
| 관리자 로그인 API (`POST /api/admin/login`, 비밀번호 → 토큰) | 🟨 |
| 관리자 API 토큰 검사 (`/api/admin/**` Bearer 토큰 보호, 만료) | 🟨 |
| 관리자 로그인 화면·토큰 저장·화면 보호·로그아웃 (React) | 🟨 ([7-5 프론트 인증 연동](#프론트-인증-연동-react)) |
| (심화) 관리자 판매 통계 API (요약·일별·월별 매출, 많이 팔린 원두) | 🟨 ([7-8](#7-8-관리자-통계-api-심화)) |
| (심화) 관리자 통계 화면 (React `/admin/stats`, 숫자 카드·막대그래프·Top 3) | 🟨 ([통계 화면](#통계-화면-react)) |

### 공통

| 기능 | 상태 |
|---|---|
| 프론트·백엔드 API 연동 (브라우저에서 실제 API 호출) | 🟨 관리자 로그인 화면(PR #15)·상품 화면(`feature/product-ui`) 연동 |

> ⚠️ **백엔드** `/api/admin/**`는 관리자 토큰으로 보호됩니다(🟨, 리뷰 전). **React** `/admin/*` 화면은 토큰이 없으면 `/admin/login`으로 이동합니다(🟨, 리뷰 전). 화면을 숨기는 것과 서버의 권한 검사는 별개이며, 데이터 보호는 서버 토큰 검사가 담당합니다.

---

## 4. 기술 스택

실제로 프로젝트에 적용된 버전입니다.

| 구분 | 기술 | 버전 |
|---|---|---|
| Language | Java | 21 (Gradle toolchain, 검증 환경: Eclipse Temurin 21.0.13) |
| Framework | Spring Boot | 4.2.0 (Spring Framework 7.1.0) |
| Build | Gradle Wrapper | 9.9.2 |
| ORM | Spring Data JPA / Hibernate ORM | 4.2.0 / 7.4.15.Final |
| Validation | Hibernate Validator | 9.1.6.Final |
| Database | H2 | 2.5.252 |
| Security | Spring Security (spring-boot-starter-security) | 7.2.0 (관리자 토큰 검사, CORS 필터) |
| 기타 | Lombok | 1.18.48 |
| Test | JUnit Jupiter (spring-boot-starter-*-test) | 6.1.3 |
| Frontend | React / React DOM | 19.3.1 |
| Build Tool | Vite (@vitejs/plugin-react) | 8.3.8 (6.3.0) |
| Routing | React Router (`react-router`) | 8.5.3 |
| Lint | oxlint | 1.95.0 |
| Runtime | Node.js | 22.22 이상 필요 (검증 환경: 26.13.0, npm 11.20.0) |

MySQL·Docker·Redis는 사용하지 않습니다.

---

## 5. 시스템 구성

```mermaid
flowchart LR
    C["고객 화면<br/>/customer"] --> FE["React SPA<br/>(Vite, :5173)"]
    A["관리자 화면<br/>/admin/*"] --> FE
    FE -. "HTTP/JSON + CORS (연동 예정)" .-> BE["Spring Boot API<br/>(:8080)"]
    BE --> DB[("H2<br/>local: 파일 / test: 인메모리")]
    SCH["배송 스케줄러 (예정)"] -.-> BE
```

| 계층 | 역할 |
|---|---|
| Controller | 요청 검증(Validation), 실제 DTO 반환 (예정) |
| Service | 배송 그룹 계산, 주문 병합, 상태 전환 등 비즈니스 규칙. 업무 오류는 `BusinessException` (예정) |
| Repository | Spring Data JPA로 DB 접근 (운영 Repository는 아직 없음) |
| Entity | `product.Product`, `order.Order`, `order.OrderItem` ([6-1](#6-1-구현된-엔티티)) |
| DB | H2 (local 프로필은 `backend/data/`의 파일 DB) |
| global/error | `GlobalExceptionHandler`가 모든 예외를 `code`/`message` 오류 응답으로 변환 |
| global/config | `/api/**` CORS 설정(`CorsConfigurationSource` 하나), JPA Auditing(Asia/Seoul `Clock`) |
| global/security | Spring Security 필터 체인: CORS 필터 → 관리자 토큰 필터 → `/api/admin/**` 인가. 인증 실패 401 JSON 작성 |
| admin | 관리자 로그인 API, `ADMIN_PASSWORD` 설정, 메모리 토큰 저장소 ([7-5](#7-5-관리자-인증)) |

> 프론트는 `/api/**` CORS 설정을 통해 실제 API를 호출합니다. 관리자 로그인 화면(PR #15)과 상품 화면(`feature/product-ui`, 리뷰 전)이 연동되어 있고, 주문 화면은 아직 연동 전입니다.

---

## 6. ERD 및 설계 의도

> 아래 테이블은 ERD 설계 기준입니다. 이를 구현한 JPA 엔티티는 [6-1. 구현된 엔티티](#6-1-구현된-엔티티)에 정리했습니다.

![ERD](../images/erd.png)

- `orders` 1:N `order_item` (`order_id` FK, 삭제 규칙 CASCADE)
- `product` 1:N `order_item` (`product_id` FK, 삭제 규칙 RESTRICT)

### product

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `product_id` | bigint | PK, 자동 증가 | 상품 ID |
| `product_name` | varchar(100) | 필수 | 상품 이름 |
| `price` | int | 필수 | 1개당 가격 (원 단위 정수) |
| `description` | text | | 상품 설명 |
| `origin` | enum | 필수 | `COLOMBIA`, `BRAZIL`, `ETHIOPIA`, `OTHER` |
| `image_path` | varchar(255) | | 이미지 경로 |
| `created_at` | datetime | 필수 | 생성일시 |
| `updated_at` | datetime | 필수 | 수정일시 |
| `is_deleted` | bool | 필수 | 논리 삭제 여부 |

### orders

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `order_id` | bigint | PK, 자동 증가 | 주문 ID |
| `email` | varchar(255) | 필수 | 고객 이메일 (고객 구분 기준) |
| `address` | varchar(255) | 필수 | 배송 주소 |
| `zipcode` | varchar(10) | 필수 | 우편번호 (앞자리 0 보존을 위해 문자열) |
| `ordered_at` | datetime | 필수 | 주문 시각 (오후 2시 기준 판단용) |
| `status` | enum | 필수, 기본 `ORDERED` | `ORDERED`, `SHIPPING`, `DELIVERED`, `CANCELLED` |
| `delivery_date` | date | 필수 | 배송 예정일 (주문 시점에 계산해 저장) |

### order_item

| 컬럼 | 타입 | 제약 | 설명 |
|---|---|---|---|
| `order_item_id` | bigint | PK, 자동 증가 | 주문 상세 ID |
| `order_id` | bigint | FK → `orders`, 필수 | 소속 주문 |
| `product_id` | bigint | FK → `product`, 필수 | 주문 상품 |
| `product_name` | varchar(100) | 필수 | **주문 당시** 상품 이름 |
| `quantity` | int | 필수 | 주문 수량 |
| `order_price` | int | 필수 | **주문 당시** 단가 |

### 설계 의도

- **테이블 이름 `orders`**: `ORDER`는 SQL 예약어라 복수형을 사용합니다.
- **주문 당시 값 스냅샷**: `order_item.product_name`, `order_price`를 따로 저장해 상품 정보가 바뀌어도 주문 내역이 유지됩니다.
- **배송 예정일 저장**: 오후 2시 기준 계산 결과를 `delivery_date`에 저장해, 배송 그룹 조회와 스케줄러 전환을 이 컬럼으로 처리합니다.
- **상품 논리 삭제**: `is_deleted`로 숨기고 행은 남겨, 과거 주문이 참조하는 상품을 보존합니다. (API 명세의 `is_delete` 표기와 통일 필요 → [14-2](#14-2-명세-보완-필요-사항))

### 주문 취소 ≠ 주문 행 물리 삭제

| 구분 | 의미 | 데이터 변화 |
|---|---|---|
| **주문 취소** (업무 기능) | 주문 상태를 `CANCELLED`로 변경 | `orders`·`order_item` 행은 **그대로 남음** |
| **주문 행 물리 삭제** (DB 규칙) | `orders` 행을 `DELETE` | FK `ON DELETE CASCADE`로 해당 `order_item`도 함께 삭제 |

- 주문 취소는 행을 지우지 않습니다. CASCADE는 **데이터 정리 등으로 주문 행 자체를 지울 때만** 적용되는 물리 규칙입니다.
- `order_item.product_id`는 `ON DELETE RESTRICT`입니다. 주문에 쓰인 상품 행은 물리 삭제할 수 없으며, 상품 삭제 기능은 `is_deleted` 플래그로 처리합니다.

### 6-1. 구현된 엔티티

> WBS 2.4. 엔티티·테스트만 구현했고, 이를 사용하는 Repository·Service·API는 아직 없습니다.

| 엔티티 | 패키지 | 테이블 | 필드 → 컬럼 |
|---|---|---|---|
| `Product` | `product` | `product` | `id`→`product_id`, `productName`→`product_name`(100), `price`, `description`→`description`(TEXT), `origin`(문자열 enum), `imagePath`→`image_path`(255), `createdAt`→`created_at`, `updatedAt`→`updated_at`, `isDeleted`→`is_deleted` |
| `Order` | `order` | `orders` | `id`→`order_id`, `email`(255), `address`(255), `zipcode`(10), `orderedAt`→`ordered_at`, `status`(문자열 enum), `deliveryDate`→`delivery_date` |
| `OrderItem` | `order` | `order_item` | `id`→`order_item_id`, `order`→`order_id`, `product`→`product_id`, `productName`→`product_name`(100), `quantity`, `orderPrice`→`order_price` |
| `Origin` | `product` | — | `COLOMBIA`, `BRAZIL`, `ETHIOPIA`, `OTHER` |
| `OrderStatus` | `order` | — | `ORDERED`, `SHIPPING`, `DELIVERED`, `CANCELLED` |

필수 여부·길이는 ERD와 같습니다. (`description`, `image_path`만 nullable)

#### 연관관계와 삭제 규칙

| 관계 | JPA 매핑 | JPA cascade | DB FK 삭제 규칙 |
|---|---|---|---|
| `OrderItem` → `Order` | `@ManyToOne(LAZY, optional=false)`, `@JoinColumn(order_id, nullable=false)` — **연관관계 주인** | 없음 | `ON DELETE CASCADE` (`@OnDelete(CASCADE)`) |
| `Order` → `orderItems` | `@OneToMany(mappedBy="order")`, 읽기 전용 목록 반환 | `PERSIST`만 | — |
| `OrderItem` → `Product` | `@ManyToOne(LAZY, optional=false)`, `@JoinColumn(product_id, nullable=false)` | 없음 | `ON DELETE RESTRICT` (`@OnDelete(RESTRICT)`) |
| `Product` → 주문 상세 | 만들지 않음 (불필요한 양방향 관계 제외) | — | — |

- **JPA cascade와 DB 삭제 규칙은 별개입니다.** JPA cascade는 애플리케이션이 엔티티를 저장·삭제할 때 연관 엔티티에 작업을 전파하는 것이고, `ON DELETE`는 DB에서 행을 지울 때 FK가 어떻게 반응하는지입니다.
- `PERSIST`만 켠 이유: 주문 생성 시 상세를 함께 저장해야 하기 때문입니다.
- orphanRemoval: 관리자 주문 수정에서 상품 목록을 교체할 때 빠진 상세를 지우기 위해 켰습니다. 주문 삭제 시에도 상세가 함께 삭제됩니다.
- `Product` 쪽으로는 cascade를 전파하지 않습니다. 주문을 지우거나 취소해도 상품은 영향받지 않습니다.

#### 스냅샷·논리 삭제·Auditing·금액 계산

| 항목 | 구현 | 비고 |
|---|---|---|
| 주문 상세 추가 | `order.add_order_item(product, quantity)` — 컬렉션과 `OrderItem.order`를 함께 설정 | 상세 목록은 외부에서 수정 불가 |
| 스냅샷 | 상세 생성 시 `Product`의 현재 `productName`·`price`를 `productName`·`orderPrice`로 복사 | 이후 상품 이름·가격이 바뀌어도 상세 값은 그대로 |
| 상품 논리 삭제 | `product.mark_deleted()` → `is_deleted = true` | 복구 기능 없음. 기존 주문 상세의 상품 참조 유지 |
| 삭제 상품 제외 | **전역 필터를 쓰지 않음** | 조건을 **직접** 걸어야 함. 고객 상품 조회는 `ProductRepository`의 `IsDeletedFalse` 메서드로 구현됨 ([7-6](#7-6-상품-api)). **주문 생성에서 삭제 상품 제외는 후속 작업** |
| 상품 정보 수정 | `product.update_info(...)` | 관리자 상품 수정용 |
| 생성·수정일 | `Product`만 JPA Auditing(`@CreatedDate`, `@LastModifiedDate`), `Clock`은 Asia/Seoul | `Order`에는 ERD에 없는 생성·수정일 컬럼을 두지 않음 |
| 항목 금액 | `orderItem.calculate_amount()` = `(long) orderPrice × quantity` | 곱하기 전에 `long`으로 변환해 int 오버플로 방지 |
| 주문 총액 | `order.calculate_total_amount()` = 항목 금액 합계 (`long`) | 합계 컬럼 없음, 상품의 현재 가격을 쓰지 않음 |
| 신규 기본값 | 상품 `isDeleted = false`, 주문 `status = ORDERED` | 생성 시 Java에서 설정 |
| 입력 조건 | 가격·수량은 1 이상, 필수 문자열·값 누락 금지 | 위반 시 `BusinessException(INVALID_INPUT)` → API에서는 400 |
| 주문 시각·배송 예정일 | 생성 시 외부에서 전달 | 14시 기준 배송일 계산은 아직 없음 |
| 상태 전환 | **메서드 없음** | 취소·배송 전환 규칙 확정 후 추가 |

#### ERD와 실제 스키마 차이 (H2 자동 생성 기준)

| 항목 | ERD | 실제 스키마 | 영향 |
|---|---|---|---|
| `description` 타입 | `text` | H2에서 `CHARACTER VARYING(1000000000)` (`TEXT` 지정) | 기능 차이 없음 |
| `origin`·`status` 타입 | enum | H2 `ENUM` 타입 (Hibernate가 생성) | `ddl-auto=update`는 기존 ENUM 컬럼에 **새 값을 추가하지 않음**. enum 값을 늘리면 local DB 컬럼을 직접 변경해야 함 |
| `status` 기본값 | `default: 'ORDERED'` | DB 기본값 없음 | 엔티티 생성 시 Java에서 `ORDERED` 설정. SQL로 직접 넣으면 기본값이 적용되지 않음 |
| 가격·수량 양수 | (명시 없음) | DB CHECK 제약 없음 | 엔티티 생성·수정 시 애플리케이션에서 검사 |
| `datetime` / `bool` | `datetime` / `bool` | `TIMESTAMP` / `BOOLEAN` | H2 대응 타입 |

---

## 7. API·응답 정책

### 7-1. 전체 API

API 명세 기준 관리자 인증 1개, 상품 7개, 주문 6개입니다. **관리자 로그인 1개와 상품 7개(PR #11, #16)를 구현했습니다. 주문은 아래 표의 구현 상태를 참고하세요.**
상품 API의 요청·응답 필드는 ERD 기준으로 정해 구현했습니다 ([7-6](#7-6-상품-api), 팀 확인 필요). 주문 생성 API는 `POST /api/orders`로 구현했습니다 ([7-7](#7-7-주문-생성-api)). 그 밖의 주문 API 요청·응답 필드는 명세가 완성되지 않아 **미확정**입니다. ([14-2. 명세 보완 필요 사항](#14-2-명세-보완-필요-사항) 참고)

| 구분 | 기능 | 사용자 | Method | URL | 성공 코드 | 설명 | 구현 상태 | 상세 명세 링크 |
|---|---|---|---|---|---|---|---|---|
| 인증 | 관리자 로그인 | 관리자 | `POST` | `/api/admin/login` | 200 | 비밀번호 확인 후 토큰 발급 ([7-5](#7-5-관리자-인증)) | 🟨 구현·테스트 통과 | — |
| 상품 | 상품 목록 조회 | 고객 | `GET` | `/api/products` | 200 | 삭제되지 않은 상품 목록 ([7-6](#7-6-상품-api)) | ✅ 완료 (PR #11) | — |
| 상품 | 상품 상세 조회 | 고객 | `GET` | `/api/products/{productId}` | 200 | 상품 1건 조회. 없거나 삭제된 상품은 404 | ✅ 완료 (PR #11) | — |
| 상품 | 상품 등록 | 관리자 | `POST` | `/api/admin/products` | 201 | 상품 등록 | ✅ 완료 (PR #11) | — |
| 상품 | 상품 수정 | 관리자 | `PUT` | `/api/admin/products/{productId}` | 200 | 상품 정보 전체 교체. 없거나 삭제된 상품은 404 | ✅ 완료 (PR #11) | — |
| 상품 | 상품 삭제 | 관리자 | `DELETE` | `/api/admin/products/{productId}` | 204 | 실제 삭제 대신 `is_deleted` 플래그 수정. 없거나 이미 삭제된 상품은 404 | ✅ 완료 (PR #11) | — |
| 상품 | 관리자용 상품 목록 | 관리자 | `GET` | `/api/admin/products` | 200 | 관리자 상품 관리 화면용. 삭제 상품 포함, `isDeleted` 표시 | ✅ 완료 (PR #16) | — |
| 상품 | 관리자용 상품 상세 | 관리자 | `GET` | `/api/admin/products/{productId}` | 200 | 관리자 상세 화면용. 삭제 상품도 조회 | ✅ 완료 (PR #16) | — |
| 주문 | 주문 생성 | 고객 | `POST` | `/api/orders` | 201 | 장바구니에서 주문 생성. 같은 이메일·배송일·주소의 ORDERED 주문이 있으면 병합(`merged: true`) ([7-7](#7-7-주문-생성-api)) | ✅ 완료 (PR #20) | — |
| 주문 | 주문 목록 조회 | 관리자 | `GET` | `/api/admin/orders` | 200 | 관리자 주문 목록 (최신순, 10개씩 페이지. 필터: status, email·address 일부, deliveryDateFrom~To. 응답 { content, page, size, totalElements, totalPages }) | 🟨 구현·테스트 통과 | — |
| 주문 | 주문 상세 조회 | 관리자 | `GET` | `/api/admin/orders/{orderId}` | 200 | 관리자 주문 1건 조회 | 🟨 구현·테스트 통과 | — |
| 주문 | 주문 수정 | 관리자 | `PUT` | `/api/admin/orders/{orderId}` | 200 | 주소·우편번호·상품 목록 교체, ORDERED만, 같은 주소면 병합 | 🟨 구현·테스트 통과 | — |
| 주문 | 주문 상태 변경 | 관리자 | `PUT` | `/api/admin/orders/{orderId}/status` | 200 | 수동 변경은 ORDERED→CANCELLED만 | 🟨 구현·테스트 통과 | — |
| 주문 | 주문 삭제 | 관리자 | `DELETE` | `/api/admin/orders/{orderId}` | 204 | 실제 삭제(주문 상세 포함), 모든 상태 허용 | 🟨 구현·테스트 통과 | — |
| 통계 (심화) | 기간 요약 | 관리자 | `GET` | `/api/admin/stats/summary` | 200 | 매출·주문 수·평균 주문 금액·상태별 주문 수·오늘 배송 ([7-8](#7-8-관리자-통계-api-심화)) | 🟨 구현·테스트 통과 | — |
| 통계 (심화) | 일별 매출 | 관리자 | `GET` | `/api/admin/stats/daily-sales` | 200 | 기간의 모든 날짜, 주문 없는 날은 0 | 🟨 구현·테스트 통과 | — |
| 통계 (심화) | 월별 매출 | 관리자 | `GET` | `/api/admin/stats/monthly-sales` | 200 | 1~12월, 주문 없는 달은 0 | 🟨 구현·테스트 통과 | — |
| 통계 (심화) | 많이 팔린 원두 | 관리자 | `GET` | `/api/admin/stats/top-products` | 200 | 판매 수량 순위 (기본 Top 3) | 🟨 구현·테스트 통과 | — |

- 상세 명세 링크는 확인된 링크가 없어 비워 두었습니다.
- `/api/admin/**`는 로그인 API(`POST /api/admin/login`)를 제외하고 모두 **`Authorization: Bearer {token}`이 필요**합니다. 앞으로 만드는 관리자 API도 `/api/admin/` 아래에 두면 별도 설정 없이 보호됩니다. ([7-5](#7-5-관리자-인증))
- 고객 API(`/api/products`, `/api/orders` 등)에는 관리자 인증을 요구하지 않습니다.
- 장바구니 화면 이동은 React 라우팅·프론트 state의 역할이고, `/api/orders`는 주문 생성만 담당하도록 구분합니다.

### 7-2. 공통 응답

`success`/`data` 같은 **성공 래퍼를 쓰지 않습니다.** 컨트롤러는 실제 DTO(또는 목록)를 그대로 반환하고, 상태 코드로 결과를 구분합니다. JSON 필드명은 **camelCase**입니다.

| 상황 | HTTP 상태 | 본문 형식 | 예시 |
|---|---|---|---|
| 조회·수정 성공 | `200 OK` | 실제 DTO 또는 DTO 배열 | `{"productId":1,"productName":"콜롬비아 원두"}` / `[{...},{...}]` |
| 생성 성공 | `201 Created` | 생성된 DTO | `{"productId":10,"productName":"에티오피아 원두"}` |
| 삭제 성공 | `204 No Content` | 본문 없음 | (빈 본문) |
| 오류 | 4xx·5xx | `code`, `message` 두 필드만 | `{"code":"PRODUCT_NOT_FOUND","message":"상품을 찾을 수 없습니다."}` |

컨트롤러 작성 예시

```java
@GetMapping("/api/products/{productId}")
public ProductResponse get_product(@PathVariable Long productId) {           // 200 + DTO
    return productService.get_product(productId);
}

@PostMapping("/api/admin/products")
public ResponseEntity<ProductResponse> create_product(@Valid @RequestBody ProductCreateRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(productService.create_product(request)); // 201
}

@DeleteMapping("/api/admin/products/{productId}")
public ResponseEntity<Void> delete_product(@PathVariable Long productId) {
    productService.delete_product(productId);
    return ResponseEntity.noContent().build();                                  // 204, 빈 본문
}

// 서비스에서 업무 오류
public void example() {
    throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);                   // 404 + code/message
}
```

> 위 코드는 **사용 방법 예시**입니다. 실제 상품 API 코드는 [7-6. 상품 API](#7-6-상품-api)를 참고하세요.

### 7-3. 공통 예외 처리

구현 위치: `backend/src/main/java/com/cafe/beanorder/global/error/`

| 클래스 | 역할 |
|---|---|
| `ErrorResponse` | 오류 본문 `{ code, message }` (record) |
| `ErrorCode` | 오류 코드별 HTTP 상태·기본 메시지 (enum, `code` = enum 이름) |
| `BusinessException` | 업무 오류 표현 (`ErrorCode` 보유) |
| `GlobalExceptionHandler` | `@RestControllerAdvice`. Spring MVC 표준 예외는 `ResponseEntityExceptionHandler`를 상속해 **원래 상태 코드를 유지**하고 본문만 `code`/`message`로 변환 |

| 발생 상황 | 예외 또는 처리 지점 | HTTP 상태 | 오류 코드 | 검증 여부 |
|---|---|---|---|---|
| 요청 DTO 검증 실패 (`@Valid @RequestBody`) | `MethodArgumentNotValidException` → `handleMethodArgumentNotValid` | 400 | `INVALID_INPUT` | ✅ MockMvc |
| 잘못된 JSON | `HttpMessageNotReadableException` → `handleHttpMessageNotReadable` | 400 | `INVALID_INPUT` | ✅ MockMvc |
| 필수 요청 본문 누락 | `HttpMessageNotReadableException` → `handleHttpMessageNotReadable` | 400 | `INVALID_INPUT` | ✅ MockMvc |
| 경로 변수·파라미터 타입 오류 | `MethodArgumentTypeMismatchException` → `handleTypeMismatch` | 400 | `INVALID_INPUT` | ✅ MockMvc |
| 필수 파라미터 누락 | `MissingServletRequestParameterException` → `handleMissingServletRequestParameter` | 400 | `INVALID_INPUT` | ✅ MockMvc |
| 메서드 파라미터 검증 실패 (`@RequestParam @Min` 등) | `HandlerMethodValidationException` → `handleHandlerMethodValidationException` | 400 | `INVALID_INPUT` | ✅ MockMvc |
| 서비스 계층 검증 실패 (`@Validated`) | `ConstraintViolationException` → `handle_constraint_violation` | 400 | `INVALID_INPUT` | ✅ MockMvc |
| 존재하지 않는 상품·주문 | `BusinessException` → `handle_business_exception` | 404 | `PRODUCT_NOT_FOUND` 등 | ✅ MockMvc |
| 업무 상태 충돌 | `BusinessException` → `handle_business_exception` | 409 | `ORDER_STATUS_CONFLICT` 등 | ✅ MockMvc |
| 지원하지 않는 HTTP 메서드 | `HttpRequestMethodNotSupportedException` (상위 클래스) | 405 (`Allow` 헤더 유지) | `METHOD_NOT_ALLOWED` | ✅ MockMvc |
| 지원하지 않는 Content-Type | `HttpMediaTypeNotSupportedException` (상위 클래스) | 415 | `UNSUPPORTED_MEDIA_TYPE` | ✅ MockMvc |
| 없는 API 경로 | `NoResourceFoundException` (상위 클래스) | 404 | `RESOURCE_NOT_FOUND` | ✅ MockMvc·실제 서버 |
| 지원하지 않는 Accept | `HttpMediaTypeNotAcceptableException` (상위 클래스) | 406 | `NOT_ACCEPTABLE` | ⬜ 미검증 |
| 그 밖의 Spring MVC 표준 예외 | 상위 클래스 → `handleExceptionInternal` | 원래 상태 유지 | 400은 `INVALID_INPUT`, 5xx는 `INTERNAL_SERVER_ERROR`, 그 외는 HTTP 상태 이름 | ⬜ 미검증 |
| 예상하지 못한 서버 오류 | `Exception` → `handle_unexpected_exception` | 500 | `INTERNAL_SERVER_ERROR` | ✅ MockMvc (로그 기록, 상세 미노출) |

- 입력 오류 `message`는 `필드명: 검증 메시지` 형식이며, 여러 개면 쉼표로 이어 붙입니다. (예: `itemName: <검증 메시지>, quantity: <검증 메시지>`) 기본 검증 메시지는 서버 JVM 언어 설정을 따르므로, 고정 문구가 필요하면 DTO 어노테이션에 `message`를 지정합니다.
- 500 응답은 일반 메시지만 반환하고, 원인과 스택 트레이스는 **서버 로그에만** 남깁니다. SQL·비밀번호·내부 클래스명은 응답에 나오지 않습니다.
- CORS로 거부된 요청(403)은 예외 처리기를 거치지 않으므로 `code`/`message` 형식이 아닙니다.
- 관리자 인증 실패(401)는 보안 필터 단계에서 끝나 `@RestControllerAdvice`를 거치지 않지만, `SecurityErrorResponseWriter`가 같은 `code`/`message` 형식으로 작성합니다.
- `fieldErrors` 등 추가 필드는 사용하지 않습니다.

오류 코드

| 코드 | HTTP 상태 | 기본 메시지 | 확정 여부 |
|---|---|---|---|
| `INVALID_INPUT` | 400 | 요청 값이 올바르지 않습니다. | 확정 (팀 요청) |
| `UNAUTHORIZED` | 401 | 관리자 인증에 실패했습니다. | 확정 (관리자 인증 요구사항) |
| `PRODUCT_NOT_FOUND` | 404 | 상품을 찾을 수 없습니다. | 확정 (팀 정책 예시) |
| `RESOURCE_NOT_FOUND` | 404 | 요청한 리소스를 찾을 수 없습니다. | 제안 (없는 URL용) |
| `METHOD_NOT_ALLOWED` | 405 | 지원하지 않는 HTTP 메서드입니다. | 제안 |
| `NOT_ACCEPTABLE` | 406 | 요청한 응답 형식을 지원하지 않습니다. | 제안 |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | 지원하지 않는 Content-Type 입니다. | 제안 |
| `INTERNAL_SERVER_ERROR` | 500 | 서버 내부 오류가 발생했습니다. 잠시 후 다시 시도해 주세요. | 제안 |
| `ORDER_NOT_FOUND` | 404 | 주문을 찾을 수 없습니다. | **제안 (팀 확정 전)** |
| `ORDER_STATUS_CONFLICT` | 409 | 현재 주문 상태에서는 요청을 처리할 수 없습니다. | **제안 (팀 확정 전)** |

### 7-4. CORS 설정

구현 위치: `global/config/CorsConfig.java`, `global/config/CorsProperties.java`

CORS 설정은 `CorsConfigurationSource` 빈 **하나**이고, Spring Security의 `CorsFilter`가 이를 사용합니다. (관리자 인증 도입 때 Spring MVC `CorsRegistry` 방식에서 옮김. 설정 값·환경변수는 그대로)
필터 단계에서 처리하기 때문에 preflight는 토큰 검사보다 먼저 응답되고, 401 인증 실패 응답에도 허용 Origin의 CORS 헤더가 붙습니다.

| 항목 | 개발 기본값 | 설정 변경 방법 |
|---|---|---|
| 허용 Origin | `http://localhost:5173`, `http://127.0.0.1:5173` | 환경변수 `CORS_ALLOWED_ORIGINS`(쉼표 구분)로 **목록 전체를 교체**. 기본값은 `application.properties`의 `app.cors.allowed-origins` |
| 적용 경로 | `/api/**` | `CorsConfig` 코드 수정 |
| 허용 메서드 | `GET`, `POST`, `PUT`, `DELETE`, `OPTIONS` | `CorsConfig` 코드 수정 |
| 허용 요청 헤더 | `Content-Type`, `Authorization` (관리자 인증으로 `Authorization` 추가) | `CorsConfig` 코드 수정 |
| 노출 응답 헤더 (`exposedHeaders`) | 없음 (토큰은 응답 본문으로 받으므로 불필요) | `CorsConfig` 코드 수정 |
| credentials | 비활성화 (`Access-Control-Allow-Credentials` 미전송) | 쿠키 인증 도입 시 재검토 |
| preflight 캐시 | 3600초 | `CorsConfig` 코드 수정 |
| 와일드카드 `*` | 사용 불가 (`*` 포함 시 서버 기동 실패) | — |

배포 주소 추가 예시 (PowerShell, 기본값을 대체하므로 개발 주소도 함께 적음)

```powershell
$env:CORS_ALLOWED_ORIGINS = "http://localhost:5173,http://127.0.0.1:5173,https://<배포주소>.vercel.app"
.\gradlew.bat bootRun
```

> ⚠️ **CORS는 인증·권한 검사가 아닙니다.** 브라우저가 다른 출처의 응답을 읽어도 되는지만 정하는 규칙이며, curl·Postman 같은 비브라우저 요청은 막지 않습니다. 관리자 API 보호는 [7-5. 관리자 인증](#7-5-관리자-인증)의 토큰 검사가 담당합니다.

| 구분 | CORS 거부 | 관리자 인증 실패 |
|---|---|---|
| 판단 기준 | 요청의 `Origin`·메서드·요청 헤더가 허용 목록에 있는가 | `Authorization: Bearer {token}`이 서버가 발급한 유효 토큰인가 |
| 처리 위치 | `CorsFilter` (먼저 실행) | 관리자 토큰 필터 → 인가 단계 (CORS 통과 후) |
| 응답 | 403, 본문 `Invalid CORS request` (`code`/`message` 형식 아님), CORS 헤더 없음 | 401, `{"code":"UNAUTHORIZED",...}`, 허용 Origin이면 CORS 헤더 포함 |
| 막는 대상 | 브라우저의 교차 출처 호출만 (curl 등은 막지 않음) | 모든 클라이언트 |

### 7-5. 관리자 인증

> 상태: 🟨 백엔드 구현·테스트 통과, 리뷰·머지 전 (`feature/admin-auth`). React 로그인 화면·연동은 [아래](#프론트-인증-연동-react)에 정리했습니다.
> 구현 위치: `admin/` (로그인 API·설정·토큰 저장소), `global/security/` (보안 필터 체인)

#### 로그인 API

`POST /api/admin/login` · `Content-Type: application/json`

```json
{ "password": "admin" }
```

| 상황 | HTTP 상태 | 응답 본문 |
|---|---|---|
| 비밀번호 일치 | 200 | `{"token":"<43자 URL-safe 문자열>"}` (래퍼 없음, 비밀번호 미포함) |
| `password` 누락·`null`·빈 문자열·공백만 | 400 | `{"code":"INVALID_INPUT","message":"password: 비밀번호를 입력해 주세요."}` |
| `password`가 문자열이 아님 (숫자·boolean·배열·객체) | 400 | `{"code":"INVALID_INPUT","message":"요청 본문이 없거나 JSON 형식이 올바르지 않습니다."}` |
| 잘못된 JSON·본문 없음 | 400 | 위와 같음 |
| JSON이 아닌 Content-Type | 415 | `{"code":"UNSUPPORTED_MEDIA_TYPE",...}` (기존 정책) |
| 비밀번호 불일치 | 401 | `{"code":"UNAUTHORIZED","message":"관리자 인증에 실패했습니다."}` |

- 위 요청 예시는 **local 프로필의 기본 관리자 비밀번호 `admin`**을 사용합니다. `ADMIN_PASSWORD`를 설정했다면 해당 값으로 요청합니다.
- 비밀번호는 입력 문자열 **그대로** 비교합니다. 앞뒤 공백 제거·대소문자 변환을 하지 않습니다. (공백만 있는 값은 입력 누락으로 400)
- 숫자 `123`을 `"123"`으로 바꾸는 Jackson 기본 변환을 이 필드에서는 막았습니다.
- 노션 명세 예시는 `success`/`data` 래퍼를 쓰지만, **팀 결정(래퍼 없이 실제 데이터 반환, [7-2](#7-2-공통-응답))을 유지**했습니다. → [14-2](#14-2-명세-보완-필요-사항)에 불일치 기록

#### 보호 경로와 인증 제외

| 경로 | 인증 | 비고 |
|---|---|---|
| `POST /api/admin/login` (정확히 이 경로·메서드) | 불필요 | `/api/admin/login/**`, `/api/admin/login/`, `GET /api/admin/login`은 제외 대상이 **아님** → 토큰 없으면 401 |
| `/api/admin`, `/api/admin/**` (모든 메서드) | **필요** | 없는 관리자 경로도 토큰이 없으면 404가 아니라 401 |
| CORS preflight (`OPTIONS` + `Origin` + `Access-Control-Request-Method`) | 불필요 | `CorsFilter`가 응답하고 끝내며 컨트롤러는 실행되지 않음. preflight가 아닌 일반 `OPTIONS`는 인증 필요 |
| 그 밖의 경로 (`/api/products`, `/api/orders` 등 고객 API) | 불필요 | 기존 404·405·415 처리 그대로 |

요청 헤더 형식: `Authorization: Bearer {token}`

다음은 모두 **401 / `UNAUTHORIZED`** 이며 응답에 `WWW-Authenticate: Bearer` 헤더가 붙습니다.

| 경우 | 예 |
|---|---|
| 헤더 없음 | — |
| 토큰 없음 | `Bearer`, `Bearer ` |
| 다른 인증 방식·형식 오류 | `Basic ...`, `Token ...`, 토큰만 단독, 공백 두 칸, 뒤 공백, `Authorization` 헤더 2개 |
| 서버가 발급하지 않은 토큰 | 임의 문자열, 발급 토큰을 한 글자 바꾼 값 |
| 만료된 토큰 | 발급 후 유효 시간이 지난 토큰 |

- 토큰은 **헤더로만** 받습니다. URL·쿼리 파라미터(`?token=`)·요청 본문의 토큰은 무시합니다.
- 인증 방식 이름 `Bearer`는 대소문자를 구분하지 않습니다(`bearer`도 허용, RFC 7235).
- 인증을 통과한 뒤 발생한 업무 오류(400·404·409·500, 없는 경로 404, 405)는 **원래 상태 코드 그대로** 응답합니다. 401로 바뀌지 않습니다.

#### 환경변수·설정

| 설정 키 | 환경변수 | 필수 | 기본값 | 설명 |
|---|---|---|---|---|
| `app.admin.password` | `ADMIN_PASSWORD` | local 프로필: 선택 / 그 외: **필수** | local 프로필만 `admin` (개발 편의), 그 외 없음 | 관리자 비밀번호. local 외 프로필에서 없거나 빈 값(공백만 포함)이면 **서버 시작 실패** |
| `app.admin.token-ttl` | `APP_ADMIN_TOKEN_TTL` | 선택 | `1h` | 토큰 유효 시간 (**팀 확정 전 임시값**). `30m`, `2h` 형식. 0 이하이면 시작 실패 |
| `app.admin.max-active-tokens` | `APP_ADMIN_MAX_ACTIVE_TOKENS` | 선택 | `100` | 메모리에 보관할 유효 토큰 최대 수. 0 이하이면 시작 실패 |

- **local 프로필(기본 실행)은 `ADMIN_PASSWORD`가 없으면 비밀번호 `admin`으로 로그인**합니다 (`application-local.properties`). 개발 편의용이므로 배포 환경에서는 local 프로필을 쓰지 말고 반드시 `ADMIN_PASSWORD`를 설정합니다.
- 실제(배포용) 비밀번호는 코드·Git·README·프론트 `VITE_` 환경변수에 넣지 않습니다. 우회 비밀번호는 없습니다.
- 비밀번호는 설정 객체 `toString`, 오류 메시지, 로그에 나오지 않습니다. (설정 오류 메시지는 값 없이 키 이름만 안내)
- 테스트는 `src/test/resources/application-test.properties`의 **테스트 전용 값**을 씁니다.
- Spring Boot 기본 사용자(`user`/생성 비밀번호 로그 출력)는 비활성화했습니다.

#### 토큰 방식과 제한

| 항목 | 내용 |
|---|---|
| 형식 | 불투명 토큰(opaque token). JWT 아님. `SecureRandom` 32바이트 → URL-safe Base64(패딩 없음, 43자). 비밀번호·고정 문자열에서 파생하지 않음 |
| 검증 | 서버가 발급해 메모리에 보관 중이고 만료 전인 토큰만 허용. 저장소에는 토큰 원문 대신 SHA-256 해시 보관 |
| 만료 | 발급 시각 + `token-ttl`. 만료 시각 **바로 전까지 유효**, 만료 시각부터 401. 시간은 Asia/Seoul `Clock` 빈 기준 (테스트에서 시계 이동으로 검증) |
| 여러 로그인 | 새 로그인은 기존 토큰을 덮어쓰지 않음. 각 토큰이 자기 만료 시각까지 유효 |
| 정리·상한 | 발급 시 만료 토큰 정리, 검증 시 만료 토큰 즉시 제거. `max-active-tokens`를 넘으면 **가장 먼저 만료될(오래된) 토큰부터 제거** |
| 동시성 | `ConcurrentHashMap` + 발급 구간 동기화. 동시 로그인에서도 상한 유지 (테스트로 확인) |
| 세션 | 서버 세션·쿠키를 만들지 않음 (`STATELESS`, `Set-Cookie` 없음 확인) |
| 로그 | 토큰·`Authorization` 헤더·비밀번호를 로그에 남기지 않음 (테스트로 확인) |
| 로그아웃 | 명세에 없어 **API 없음**. 프론트에서 토큰을 지우면 그 브라우저에서는 로그아웃이지만, 서버의 토큰은 만료 시각까지 유효 |

⚠️ 메모리 저장소의 제한

- **서버를 재시작하면 기존 토큰이 모두 무효**가 됩니다. 관리자는 다시 로그인해야 합니다.
- 서버가 **여러 인스턴스**이면 인스턴스끼리 토큰을 공유하지 못합니다. 그때는 공유 토큰 저장소가 필요합니다.
- 이번 범위에서는 Redis·DB 토큰 저장소·JWT·refresh token을 추가하지 않았습니다.

#### CSRF·세션 설정 이유

- **CSRF 보호는 비활성화**했습니다. CSRF는 브라우저가 쿠키·세션을 **자동으로** 붙이는 점을 악용하는 공격입니다. 이 API는 세션·쿠키 인증을 쓰지 않고, 프론트 코드가 **직접** 넣는 `Authorization` 헤더만 인증 수단이라, 다른 사이트가 사용자 몰래 인증된 요청을 만들 수 없습니다.
- 앞으로 쿠키 기반 인증으로 바꾸면 CSRF 보호를 다시 켜야 합니다.
- 폼 로그인·HTTP Basic·기본 로그인 화면·로그아웃 페이지는 사용하지 않습니다.

#### 프론트 인증 연동 (React)

> 상태: 🟨 구현, 리뷰 전. 관리자 로그인 화면 `/admin/login`과 관리자 화면 보호·로그아웃을 구현했습니다.

| 파일 | 역할 |
|---|---|
| `src/api/apiClient.js` | 공통 요청 `request_api`. `VITE_API_BASE_URL` + 경로 연결(슬래시 중복 제거), 오류를 `ApiError { kind, status, code, message }`로 변환. 인증 헤더 없음 |
| `src/api/adminApi.js` | `login_admin(password)`, 관리자 요청 `request_admin(path, options)`. **`Authorization: Bearer` 는 여기서만** 붙임 |
| `src/auth/adminTokenStorage.js` | 토큰 저장·조회·삭제를 이 파일에서만 처리 (`sessionStorage` 키 `adminToken`) |
| `src/auth/AdminAuthProvider.jsx` · `adminAuthContext.js` | React 인증 상태 ↔ 저장소 동기화, `useAdminAuth()` 로 `{ isAuthenticated, authNotice, login, logout }` 제공 |
| `src/auth/RequireAdminAuth.jsx` | 보호 라우트. 토큰이 없으면 `/admin/login` 으로 replace 이동 |
| `src/pages/admin/AdminLoginPage.jsx` | 로그인 화면 (관리자 헤더·메뉴 없음) |

**환경변수:** `frontend/.env.example`을 복사해 `frontend/.env.local`에 `VITE_API_BASE_URL=http://localhost:8080`을 설정합니다. 배포 주소는 소스에 넣지 않고 배포 환경변수로 설정합니다. 값이 없으면 요청을 보내지 않고 콘솔에 원인을 출력하며, 로그인 화면에 설정 오류를 안내합니다. 환경변수를 바꾼 뒤에는 개발 서버를 다시 시작합니다.

**토큰 저장: 이번 구현의 선택으로 `sessionStorage` 사용** (팀 전체 최종 보안 정책은 아직 미확정 → [14-1](#14-1-미확정-정책))

- 새로고침하면 유지되고, 탭을 닫으면 사라집니다. 비밀번호는 어디에도 저장·기록하지 않습니다.
- 토큰은 불투명 문자열이므로 디코딩하거나 만료 시각을 추측하지 않습니다.
- `sessionStorage`는 JavaScript로 읽을 수 있어 **XSS에 안전한 저장소가 아닙니다.** 사용자 입력을 HTML로 넣는 코드(`dangerouslySetInnerHTML` 등)를 피해야 합니다.
- **토큰이 있다고 서버 검증이 끝난 것은 아닙니다.** 별도 검증 API가 없으므로, 서버 재시작·만료로 무효가 된 토큰은 실제 관리자 API가 401을 돌려줄 때 처리됩니다. (아직 관리자 화면이 API를 호출하지 않아, 지금은 화면 이동만으로는 무효 토큰을 알 수 없습니다)

**라우팅**

| 경로 | 동작 |
|---|---|
| `/admin/login` | 공개. 이미 로그인 상태면 `/admin/products`로 이동 |
| `/admin` | 로그인 상태면 `/admin/products`, 아니면 `/admin/login` (replace) |
| `/admin/products`, `/admin/orders`, `/admin/*` | 보호 라우트(`RequireAdminAuth`) 안의 `AdminLayout`. 토큰 없으면 `/admin/login` (replace) |

**오류 처리**

| 상황 | 처리 |
|---|---|
| 로그인 400 / 401 | 로그인 화면에 오류 표시 (로그인 상태 변화 없음) |
| 로그인 네트워크 오류 / 5xx / 그 밖의 상태 | 원인을 구분한 문구로 표시. 본문이 비었거나 JSON이 아니어도 원래 status 유지 |
| 관리자 요청 401 | 저장 토큰과 React 상태를 함께 지우고 `/admin/login`으로 이동, "로그인이 만료되었거나 인증이 유효하지 않습니다" 안내. `ApiError.kind === 'unauthorized'` |
| 여러 관리자 요청이 동시에 401 | 요청에 쓴 토큰이 이미 지워졌으면 무시 → 이동·안내는 한 번만 |
| 관리자 요청 400·404·409·500 | 로그인 상태 유지, `ApiError(kind 'http')`를 그대로 던짐 |

**로그아웃:** 관리자 헤더의 "로그아웃" 버튼은 **브라우저의 토큰만 지우고** `/admin/login`으로 이동합니다. 백엔드에 로그아웃 API가 없으므로 **서버에 발급된 토큰은 즉시 폐기되지 않고 만료 시각까지 유효**합니다.

**관리자 API 호출 예시 (상품·주문 화면 담당자용)**

```js
import { request_admin } from '../../api/adminApi.js'

async function load_orders() {
  try {
    const orders = await request_admin('/api/admin/orders')             // GET
    setOrders(orders)
  } catch (error) {
    if (error.kind === 'unauthorized') return  // 로그인 화면으로 이동 중 (안내는 로그인 화면이 표시)
    setErrorMessage(error.message)             // 400·404·409·500·네트워크 오류는 화면에 표시
  }
}

await request_admin(`/api/admin/products/${productId}`, { method: 'PUT', body: productForm })  // body는 객체 그대로
```

고객 API(`/api/products` 등)는 `request_api`를 사용하며 관리자 토큰을 붙이지 않습니다.

### 7-6. 상품 API

> 고객 목록·상세 조회와 관리자 등록·수정·논리 삭제(5개)는 PR #11, 관리자용 목록·상세 조회(2개)는 PR #16으로 `dev`에 머지됐습니다. 이 API를 쓰는 고객·관리자 상품 화면은 `feature/product-ui`(리뷰 전)입니다 ([상품 화면](#상품-화면-react)).
> 요청·응답 필드는 ERD 기준으로 정했으며 **팀 확인이 필요**합니다.

구현 위치: `backend/src/main/java/com/cafe/beanorder/product/`

| 클래스 | 역할 |
|---|---|
| `ProductController` | 고객 API (`/api/products`), 삭제되지 않은 상품만 조회 |
| `AdminProductController` | 관리자 API (`/api/admin/products`), 삭제 상품 포함 목록·상세 조회, 등록·수정·논리 삭제. 토큰 검사는 [7-5](#7-5-관리자-인증)의 보안 설정이 담당 |
| `ProductService` | 조회·등록·수정·삭제 처리, 없는 상품은 `BusinessException(PRODUCT_NOT_FOUND)` |
| `ProductRepository` | 고객용 `findAllByIsDeletedFalseOrderByIdAsc`·`findByIdAndIsDeletedFalse`, 관리자용 `findAllByOrderByIdAsc`·`findById` (수정·삭제는 `findById` 후 삭제 여부 확인) |
| `ProductRequest` | 등록·수정 요청 (record) |
| `ProductResponse` / `AdminProductResponse` | 고객용 / 관리자용 응답 (record) |
| `ProductDataInitializer` | local 프로필에서 상품 테이블이 비어 있으면 기본 상품 등록 |

#### 요청 (`POST`·`PUT` 공통)

| 필드 | 타입 | 필수 | 검증 |
|---|---|---|---|
| `productName` | string | O | 공백 불가, 100자 이하 |
| `price` | number | O | 1 이상 |
| `description` | string | | — |
| `origin` | string | O | `COLOMBIA`, `BRAZIL`, `ETHIOPIA`, `OTHER` 중 하나 (그 외 값은 400) |
| `imagePath` | string | | 255자 이하 |

`PUT`은 **전체 교체**입니다. `description`·`imagePath`를 빼고 보내면 `null`로 저장됩니다.

```json
{"productName":"Colombia Narino","price":5000,"description":"균형 잡힌 산미와 단맛이 있는 원두","origin":"COLOMBIA","imagePath":null}
```

#### 응답

| 필드 | 고객용 (`ProductResponse`) | 관리자용 (`AdminProductResponse`) |
|---|---|---|
| `productId`, `productName`, `price`, `description`, `origin`, `imagePath` | O | O |
| `isDeleted` | — | O |
| `createdAt`, `updatedAt` | — | O (ISO-8601 `LocalDateTime` 문자열, Asia/Seoul) |

- 고객 API 2개는 고객용 응답, 관리자 API 4개(목록·상세·등록·수정)는 관리자용 응답을 반환합니다. 삭제는 204 빈 본문입니다.
- 목록(고객·관리자)은 `productId` 오름차순이며 페이지 나누기는 없습니다. 관리자 목록·상세에는 삭제된 상품도 `isDeleted: true`로 포함됩니다.

#### 오류

| 상황 | HTTP 상태 | 코드 |
|---|---|---|
| 요청 값 검증 실패, 잘못된 `origin`, 잘못된 JSON | 400 | `INVALID_INPUT` |
| 관리자 API에 토큰 없음·잘못된 토큰 | 401 | `UNAUTHORIZED` |
| 없는 상품 (고객·관리자 공통) | 404 | `PRODUCT_NOT_FOUND` |
| 고객 상세에서 삭제된 상품 | 404 | `PRODUCT_NOT_FOUND` |
| 삭제된 상품 수정·재삭제 | 404 | `PRODUCT_NOT_FOUND` (복구 기능이 없어 삭제 상품은 더 바꾸지 않음. 409로 할지는 [14-1](#14-1-미확정-정책)) |

#### 기본 상품 (local 프로필)

`ProductDataInitializer`가 서버 시작 시 **상품 테이블이 비어 있을 때만** 아래 상품을 넣습니다. 재시작해도 중복되지 않으며, test 프로필에서는 동작하지 않습니다. 기본 상품으로 다시 시작하려면 서버를 끄고 `backend/data` 폴더를 지운 뒤 다시 실행합니다.

| 상품명 | 가격 | 원산지 | 이미지 경로 |
|---|---|---|---|
| Colombia Narino | 5,000 | `COLOMBIA` | `/images/products/colombia-narino.jpg` |
| Brazil Serra Do Caparao | 6,000 | `BRAZIL` | `/images/products/brazil-serra-do-caparao.jpg` |
| Colombia Quindio | 8,000 | `COLOMBIA` | `/images/products/colombia-quindio.jpg` |
| Ethiopia Sidamo | 7,000 | `ETHIOPIA` | `/images/products/ethiopia-sidamo.jpg` |

- 이미지 파일은 `frontend/public/images/products/`에 있습니다 (PR #27). 이미 기본 상품이 들어간 로컬 DB에는 이미지 경로가 없으니, 사진을 보려면 위 방법으로 `backend/data`를 지우고 다시 실행합니다.

#### 상품 화면 (React)

> 🟨 구현, 리뷰 전 (`feature/product-ui`). 장바구니 담기·주문은 주문 생성 담당 작업에서 상품 카드의 `action` 자리에 연결합니다.

| 화면 | 사용 API | 내용 |
|---|---|---|
| `/customer` 원두 상품 | `GET /api/products` | 상품 카드 목록(이미지·원산지·상품명·설명·가격). 이미지 경로가 없거나 불러오지 못하면 "이미지 준비 중" 표시 |
| `/admin/products` 상품 관리 | `GET`·`POST /api/admin/products`, `PUT`·`DELETE /api/admin/products/{productId}` | 삭제 상품 포함 표, 등록·수정 모달, 삭제 확인 창. **삭제된 상품은 "삭제됨"으로 표시하고, 수정·삭제 버튼 대신 "변경 불가"로 표시** (서버도 404) |

| 파일 | 역할 |
|---|---|
| `src/api/productApi.js` | 상품 API 호출(`get_products`, `get_admin_products`, `create_product`, `update_product`, `delete_product`), 원산지 선택지·가격 표시 |
| `src/components/product/useProductList.js` | 목록 불러오기 공통 훅 (로딩·오류·다시 불러오기, 401은 오류로 표시하지 않음) |
| `src/components/product/ProductCard.jsx` | 고객 상품 카드 |
| `src/components/product/ProductFormModal.jsx` | 관리자 등록·수정 모달. 서버 규칙(상품명 1~100자, 가격 1원 이상 정수, 원산지 필수, 이미지 경로 255자 이하)을 먼저 검사하고, 서버 오류 문구는 모달 안에 표시 |
| `src/styles/product.css` | 상품 카드·관리자 표·폼 스타일 (`index.css`에서 import) |

- 등록·수정·삭제 후에는 목록을 서버에서 다시 불러옵니다. 관리자 요청이 401이면 `request_admin`이 로그인 화면으로 보냅니다.
- 작은 화면에서는 관리자 표만 가로로 스크롤되고 페이지 폭은 넘치지 않습니다.

### 7-7. 주문 생성 API

> 백엔드는 PR #20(주소 앞뒤 공백 무시는 PR #19)으로 `dev`에 머지됐습니다. 고객 주문 화면은 아래 [주문 화면 (React)](#주문-화면-react)를 참고하세요.

구현 위치: `backend/src/main/java/com/cafe/beanorder/order/` (`OrderController`, `OrderService`, `DeliveryDateCalculator`, `OrderCreateRequest`, `OrderCreateResponse`)

#### 요청 (`POST /api/orders`, 인증 없음)

| 필드 | 타입 | 필수 | 검증 |
|---|---|---|---|
| `email` | string | O | 공백 불가, 이메일 형식, 255자 이하 |
| `address` | string | O | 공백 불가, 255자 이하 |
| `zipcode` | string | O | 숫자 5자리 (`\d{5}`) |
| `items` | array | O | 1개 이상. 각 항목 `{ productId: number(필수), quantity: number(1 이상) }` |

```json
{"email":"customer@example.com","address":"서울시 강남구 테헤란로 1","zipcode":"06234","items":[{"productId":1,"quantity":2}]}
```

#### 처리 규칙

- 배송 예정일: 주문 시각이 오후 2시 **전이면 당일, 이후면 다음 날** (`DeliveryDateCalculator`)
- 같은 요청 안에 같은 상품이 여러 번 있으면 수량을 합칩니다.
- 같은 이메일 + 배송 예정일 + 주소(앞뒤 공백 제거 후 비교) + `ORDERED` 상태인 주문이 있으면 **기존 주문에 병합**합니다. 같은 상품은 수량을 더하고, 우편번호는 비교하지 않습니다. ([2-2](#2-2-배송-그룹과-주문-병합))
- 응답 금액은 주문 당시 단가(`orderPrice`) 기준입니다.

#### 응답 (201)

| 필드 | 설명 |
|---|---|
| `orderId`, `email`, `address`, `zipcode`, `status` | 주문 정보 (병합 시 기존 주문 기준) |
| `orderedAt` | 주문 시각 (ISO-8601 `LocalDateTime`, Asia/Seoul) |
| `deliveryDate` | 배송 예정일 (`yyyy-MM-dd`) |
| `merged` | 기존 주문에 병합됐으면 `true` |
| `totalPrice` | 주문 전체 금액 (병합 시 합쳐진 주문 전체) |
| `items` | `[{ orderItemId, productId, productName, quantity, orderPrice }]` |

#### 오류

| 상황 | HTTP 상태 | 코드 |
|---|---|---|
| 요청 값 검증 실패 (빈 값, 이메일 형식, 우편번호 형식, 빈 `items`, 수량 0 이하), 잘못된 JSON | 400 | `INVALID_INPUT` |
| 없거나 삭제된 상품 | 404 | `PRODUCT_NOT_FOUND` |

#### 주문 화면 (React)

> 🟨 장바구니는 PR #24로 머지, 주문 폼·주문 결과·화면 스타일은 리뷰 전 (`feature/order-create-front`).

| 화면 | 사용 API | 내용 |
|---|---|---|
| `/customer` 원두 상품·주문 | `GET /api/products`, `POST /api/orders` | 왼쪽 상품 카드 목록, 오른쪽 장바구니·주문 폼(좁은 화면에서는 세로 배치). 담기 → 수량 변경·삭제 → 이메일·주소·우편번호 입력 → 주문 → 결과 안내(병합 시 별도 안내) |

| 파일 | 역할 |
|---|---|
| `src/api/customerApi.js` | 주문 생성 호출 (`create_order`) |
| `src/pages/CustomerPage.jsx` | 장바구니 state(담기·수량 증감·삭제), 장바구니를 주문 `items`로 바꿔 주문 요청, 성공 시 결과 표시·장바구니 비우기 |
| `src/components/order/CartPanel.jsx` | 장바구니 목록·수량 버튼·줄 금액·합계 (state 없이 props로 표시) |
| `src/components/order/CustomerOrderForm.jsx` | 이메일·주소·우편번호 입력과 검증(서버 규칙과 같게), 제출 중 중복 방지, 서버 오류 문구 표시 |
| `src/components/order/OrderResult.jsx` | 주문 번호·배송 예정일·배송지·상품·총액 안내, `merged` 시 병합 안내 |
| `src/styles/checkout.css` | 2단 배치·장바구니·주문 폼·결과 스타일 (`index.css`에서 import). 관리자 주문 화면의 `.order-form`과 겹치지 않게 `cart-*`·`checkout-*`·`order-result-*` 사용 |

- 장바구니는 새로고침하면 비워집니다 (서버·브라우저 저장소에 보관하지 않음).
- 주문 중 상품이 삭제돼 404가 오면 고객용 안내로 바꿔 보여 주고 상품 목록을 다시 불러옵니다.

### 7-8. 관리자 통계 API (심화)

> 🟨 구현·테스트 통과, 리뷰 전 (`feature/admin-stats`). [12. 심화 과제](#12-심화-과제)의 "관리자 통계 대시보드"용 API와 화면입니다 ([통계 화면](#통계-화면-react)).

구현 위치: `backend/src/main/java/com/cafe/beanorder/stats/`. 주문 데이터를 **읽어서 집계만** 하고 주문·상품 데이터는 바꾸지 않습니다. `/api/admin/**` 아래라 관리자 토큰이 필요합니다.

#### 집계 기준

| 항목 | 기준 |
|---|---|
| 매출에 넣는 주문 | `ORDERED`·`SHIPPING`·`DELIVERED` (**취소 `CANCELLED`는 제외**) |
| 매출 금액 | **주문 당시 단가 × 수량** (`order_item.order_price`). 상품 가격을 바꾸거나 상품을 삭제해도 과거 매출은 그대로 |
| 날짜 | **주문 시각**(`ordered_at`, Asia/Seoul) 기준 |
| 기간 | `from`·`to`(`yyyy-MM-dd`, 두 날짜 포함). 없으면 **오늘까지 최근 30일**, 최대 366일 |
| 삭제된 상품 | 판매 기록이 있으면 순위에 포함하고 `isDeleted: true`로 표시 |

#### API

| API | 파라미터 (모두 선택) | 응답 |
|---|---|---|
| `GET /api/admin/stats/summary` | `from`, `to` | `from`, `to`(적용된 기간), `totalSales`, `orderCount`, `averageOrderAmount`(원 단위 내림), `itemQuantity`, `statusCounts`(`ordered`·`shipping`·`delivered`·`cancelled`, 취소 포함), `todayDelivery`(배송 예정일이 오늘인 주문의 `date`·`orderCount`·`sales`, 취소 제외, 기간과 무관) |
| `GET /api/admin/stats/daily-sales` | `from`, `to` | `[{ date, orderCount, sales }]` 기간의 모든 날짜 오름차순, 주문 없는 날은 0 |
| `GET /api/admin/stats/monthly-sales` | `year` (기본 올해, 2000~2100) | `[{ month, orderCount, sales }]` 1~12월, 주문 없는 달은 0 |
| `GET /api/admin/stats/top-products` | `from`, `to`, `limit` (기본 3, 1~10) | `[{ rank, productId, productName, origin, isDeleted, quantity, sales }]` 판매 수량 → 매출 → 상품 ID 순 |

응답 예시 (`/summary`)

```json
{
  "from": "2026-11-01", "to": "2026-11-30",
  "totalSales": 59000, "orderCount": 3, "averageOrderAmount": 19666, "itemQuantity": 9,
  "statusCounts": { "ordered": 3, "shipping": 0, "delivered": 0, "cancelled": 0 },
  "todayDelivery": { "date": "2026-11-30", "orderCount": 3, "sales": 59000 }
}
```

#### 오류

| 상황 | 응답 |
|---|---|
| `from`이 `to`보다 늦음, 기간 366일 초과, 날짜 형식 오류, `limit`·`year` 범위 밖 | 400 `INVALID_INPUT` |
| 관리자 토큰 없음·만료 | 401 `UNAUTHORIZED` |

| 클래스 | 역할 |
|---|---|
| `AdminStatsController` | 통계 API 4개 |
| `StatsService` | 기간 기본값·검사, 빈 날짜·빈 달을 0으로 채우기, 순위 붙이기 |
| `StatsRepository` | 집계 쿼리 (`group by` 날짜·월·상품·상태, `sum`, `count`). 주문 저장용 `OrderRepository`와 분리한 읽기 전용 Repository |
| `SalesSummaryResponse`, `DailySalesResponse`, `MonthlySalesResponse`, `TopProductResponse` | 응답 (record) |

#### 통계 화면 (React)

> 🟨 구현, 리뷰 전 (`feature/admin-stats`). 관리자 메뉴의 "통계"(`/admin/stats`). 관리자 보호 라우트 안에 있어 로그인하지 않으면 `/admin/login`으로 이동합니다.

| 영역 | 사용 API | 내용 |
|---|---|---|
| 기간 선택 | — | 최근 7일 / 최근 30일(기본). 월 단위 실적은 아래 월별 매출로 확인. 바꾸면 아래 요약·일별·Top 3를 다시 불러옴 |
| 숫자 카드 | `/summary` | 총매출(판매 수량), 주문 수, 평균 주문 금액, 오늘 배송 예정(건수·금액) |
| 일별 매출 | `/daily-sales` | 막대그래프. 마우스를 올리면 날짜·주문 수·금액. 판매가 없으면 안내 |
| 많이 팔린 원두 Top 3 | `/top-products` | 순위·상품명·원산지·판매 수량·매출. 삭제된 상품은 "판매 중지" 배지 |
| 주문 상태 | `/summary` | 상태별 주문 수 (취소 포함) |
| 월별 매출 | `/monthly-sales` | 1~12월 막대그래프, 연도 앞뒤 이동 (올해 이후는 이동 불가) |

| 파일 | 역할 |
|---|---|
| `src/api/statsApi.js` | 통계 API 4개 호출(`request_admin`), 기간 선택지·날짜 계산 |
| `src/pages/admin/AdminStatsPage.jsx` | 통계 화면 |
| `src/components/stats/StatCard.jsx` | 숫자 카드 |
| `src/components/stats/BarChart.jsx` | CSS 막대그래프 (차트 라이브러리 없음). 화면 읽기 도구용 숨김 표 포함 |
| `src/components/stats/useAsyncData.js` | 기간·연도가 바뀌면 다시 불러오기, 로딩·오류·다시 시도 (401은 오류로 표시하지 않음) |
| `src/styles/stats.css` | 통계 화면 스타일 (`index.css`에서 import) |

- 관리자 메뉴(`AdminLayout.jsx`)에 "통계"를, 라우트(`App.jsx`)의 관리자 보호 구역에 `stats`를 한 줄씩 추가했습니다.
- 표·배지는 공용 `.admin-table`(product.css), `.status-badge`를 같이 씁니다.

---

## 8. 실제 프로젝트 구조

```
.
├── .github/
│   └── pull_request_template.md
├── backend/
│   ├── build.gradle / settings.gradle
│   ├── gradlew / gradlew.bat / gradle/wrapper/   # Gradle Wrapper 9.9.2
│   ├── config/
│   │   └── local-db.properties.example           # 실제 local-db.properties 는 Git 제외
│   └── src/
│       ├── main/java/com/cafe/beanorder/
│       │   ├── BeanOrderApplication.java          # 시간대 Asia/Seoul 설정
│       │   ├── product/                            # Product, Origin, 상품 Controller(고객·관리자)·Service·Repository·DTO, ProductDataInitializer
│       │   ├── order/                              # Order, OrderItem, OrderStatus (엔티티만, API 없음)
│       │   ├── admin/                              # AdminLoginController, AdminAuthService, AdminTokenStore, AdminAuthProperties 등 (관리자 로그인·토큰)
│       │   ├── stats/                              # (심화) 관리자 통계: AdminStatsController, StatsService, StatsRepository(집계 쿼리), 응답 DTO
│       │   └── global/
│       │       ├── config/                         # CorsConfig, CorsProperties, JpaAuditingConfig
│       │       ├── error/                          # ErrorResponse, ErrorCode, BusinessException, GlobalExceptionHandler, DomainPreconditions
│       │       └── security/                       # SecurityConfig, AdminTokenAuthenticationFilter, SecurityErrorResponseWriter
│       ├── main/resources/
│       │   ├── application.properties              # 기본 프로필 local, 포트 8080, CORS 허용 Origin, 관리자 인증 설정
│       │   └── application-local.properties        # H2 파일 DB, ddl-auto=update
│       └── test/
│           ├── java/com/cafe/beanorder/
│           │   ├── BeanOrderApplicationTests.java
│           │   ├── product/                        # 상품 엔티티·API(보안 필터 포함)·기본 상품 등록 테스트
│           │   ├── stats/StatsApiTest.java         # 통계 집계(취소 제외·주문 당시 가격·빈 날짜 0·순위)·입력 검사·인증 테스트
│           │   ├── order/OrderEntityTest.java      # 주문·상세 관계, 스냅샷, 금액, FK 삭제 규칙
│           │   ├── support/MutableTestClock.java   # 테스트용 시간 제어 Clock
│           │   ├── admin/                          # 관리자 인증 통합·실서버·설정 실패·토큰 저장소 테스트
│           │   └── global/
│           │       ├── dbcheck/                    # 테스트 전용 엔티티·Repository·DB 연결 테스트
│           │       ├── support/                    # 테스트 전용 컨트롤러 (공개·관리자, 운영 jar 미포함)
│           │       ├── error/                      # 공통 응답·예외 처리 MockMvc 테스트 (보안 필터 포함)
│           │       └── config/                     # CORS MockMvc 테스트 (보안 필터 포함)
│           └── resources/application-test.properties  # H2 인메모리, ddl-auto=create-drop, 테스트 전용 관리자 비밀번호
├── docs/
│   └── images/erd.png                              # ERD 이미지
├── frontend/
│   ├── package.json / package-lock.json
│   ├── .env.example                                # VITE_API_BASE_URL 예시 (.env.local 은 Git 제외)
│   ├── vite.config.js                              # 개발 서버 포트 5173 고정
│   └── src/
│       ├── main.jsx / App.jsx                      # BrowserRouter, 라우트 정의 (고객·관리자 레이아웃 분리, 관리자 보호 라우트)
│       ├── api/
│       │   ├── apiClient.js                        # 공통 요청 request_api, ApiError (VITE_API_BASE_URL)
│       │   ├── adminApi.js                         # login_admin, 관리자 요청 request_admin (Bearer 토큰·401 처리)
│       │   ├── productApi.js                       # 상품 API 호출, 원산지 선택지·가격 표시
│       │   ├── customerApi.js                      # 고객 주문 생성 create_order (POST /api/orders)
│       │   └── statsApi.js                         # (심화) 관리자 통계 API 호출, 기간 계산
│       ├── auth/
│       │   ├── adminTokenStorage.js                # 관리자 토큰 저장·조회·삭제 (sessionStorage)
│       │   ├── AdminAuthProvider.jsx / adminAuthContext.js  # 인증 상태, useAdminAuth()
│       │   └── RequireAdminAuth.jsx                # 관리자 보호 라우트
│       ├── index.css                               # 전역 스타일 진입점 (styles/* import)
│       ├── styles/
│       │   ├── fonts.css                           # SUIT 웹폰트(@font-face, jsDelivr CDN)
│       │   ├── tokens.css                          # 색상·간격·폰트·radius CSS 변수 (공통 기준값)
│       │   ├── base.css                            # 기본 요소·포커스·.container
│       │   ├── layout.css                          # 고객·관리자 레이아웃
│       │   ├── components.css                      # 공통 UI 컴포넌트
│       │   ├── product.css                         # 상품 카드·관리자 상품 표·폼
│       │   ├── checkout.css                        # 고객 2단 배치·장바구니·주문 폼·주문 결과
│       │   └── stats.css                           # (심화) 통계 화면: 숫자 카드·막대그래프
│       ├── layouts/
│       │   ├── CustomerLayout.jsx                  # 고객: 공지 바·헤더·본문·푸터
│       │   └── AdminLayout.jsx                     # 관리자: 헤더(로그아웃)·메뉴(활성 표시)·본문
│       ├── components/common/                      # 공통 UI (index.js에서 한 번에 import)
│       │   ├── Button / InputField / TextareaField / SelectField
│       │   ├── Modal / ConfirmDialog
│       │   ├── StateMessages.jsx                   # LoadingState·EmptyState·ErrorState
│       │   └── PageHeader.jsx                      # 페이지 제목·설명·작업 버튼
│       ├── components/product/                     # 상품 화면 전용
│       │   ├── ProductCard.jsx                     # 고객 상품 카드
│       │   ├── ProductFormModal.jsx                # 관리자 등록·수정 모달
│       │   └── useProductList.js                   # 상품 목록 불러오기 훅
│       ├── components/order/                       # 주문 화면 (고객 주문 부분)
│       │   ├── CartPanel.jsx                       # 장바구니 목록·수량·합계
│       │   ├── CustomerOrderForm.jsx               # 고객 주문 폼 (이메일·주소·우편번호 검증)
│       │   └── OrderResult.jsx                     # 주문 완료·병합 안내
│       ├── components/stats/                       # (심화) 통계 화면 전용
│       │   ├── StatCard.jsx / BarChart.jsx         # 숫자 카드, CSS 막대그래프
│       │   └── useAsyncData.js                     # 기간·연도별 불러오기 훅
│       └── pages/
│           ├── CustomerPage.jsx                    # /customer (원두 상품 목록·장바구니·주문)
│           ├── NotFoundPage.jsx                    # 404
│           ├── admin/
│           │   ├── AdminLoginPage.jsx              # /admin/login (헤더·메뉴 없는 단독 화면)
│           │   ├── AdminProductsPage.jsx           # /admin/products (상품 목록·등록·수정·삭제)
│           │   ├── AdminOrdersPage.jsx             # /admin/orders
│           │   └── AdminStatsPage.jsx              # /admin/stats (심화, 통계)
│           └── dev/UiGuidePage.jsx                 # /ui-guide (개발 서버 전용, 배포 빌드 제외)
├── .gitignore
└── README.md
```

---

## 9. 팀 구성 및 역할

> 팀원 이름·GitHub 계정·역할 분담은 아직 이 문서에 확정되지 않았습니다. 확정 후 채워 주세요.

| 이름 | GitHub | 백엔드 | 프론트엔드 |
|---|---|---|---|
| (미정) | (미정) | (미정) | (미정) |

---

## 10. 협업 규칙

### 브랜치 전략

| 브랜치 | 용도 |
|---|---|
| `main` | 배포·제출 기준 |
| `dev` | 개발 통합 브랜치, 모든 작업 PR의 대상 |
| `feature/{작업명}` | 기능·설정 작업 (예: `feature/project-setup`) |

- 작업 브랜치는 `dev`에서 만들고, `dev`로 PR을 엽니다.
- 머지는 통합 담당자가 리뷰 후 진행합니다. force push는 하지 않습니다.
- PR은 [.github/pull_request_template.md](../../.github/pull_request_template.md) 양식을 따릅니다.

### 커밋 메시지

`타입: 내용` 형식을 사용합니다.

| 타입 | 용도 |
|---|---|
| `feat` | 기능 추가 |
| `fix` | 버그 수정 |
| `refactor` | 동작 변경 없는 코드 개선 |
| `test` | 테스트 추가·수정 |
| `docs` | 문서 |
| `chore` | 빌드·설정·환경 |

### 이름 규칙

| 대상 | 규칙 | 예시 |
|---|---|---|
| 변수명, JSON 필드명 | camelCase | `deliveryDate`, `orderPrice` |
| 직접 작성하는 함수·메서드 | snake_case | `calculate_delivery_date()` |
| 클래스, React 컴포넌트 | PascalCase | `OrderService`, `AdminOrdersPage` |
| DB 컬럼 | ERD의 snake_case | `delivery_date`, `is_deleted` |

예외: React Hook(`useState` 등), 프레임워크 필수 메서드와 오버라이드(`main`, `toString` 등), Spring Data JPA 파생 쿼리 메서드(`findByEmail` 등)는 각 프레임워크 규칙을 따릅니다.

---

## 11. 일정

### WBS - 환경 세팅

| 번호 | 구분 | 작업 | 담당 | 시작 | 종료 | 상태 | 산출물 |
|---|---|---|---|---|---|---|---|
| 미확인 | 환경 세팅 | Spring Boot 프로젝트 생성 및 DB 연결 | 미확인 | 11.26 ※ | 11.26 ※ | 완료 (PR #1 리뷰 후 `dev` 머지) | `backend/` |
| 미확인 | 환경 세팅 | React 프로젝트 생성 및 라우팅 | 미확인 | 11.26 ※ | 11.26 ※ | 완료 (PR #1 리뷰 후 `dev` 머지) | `frontend/` |
| 2.3 | 환경 세팅 | 공통 응답·예외 처리·CORS 설정 | D | 11.27 | 11.27 | 완료 (PR #2 `dev` 머지) | 공통 모듈 (`global/error`, `global/config`) |
| 2.4 | 환경 세팅 | 공통 엔티티 구성 (Product, Order, OrderItem) | 미확인 | 미확인 | 미확인 | 완료 (PR #4 `dev` 머지) | `product`·`order` 엔티티, `JpaAuditingConfig` |
| 미확인 | 관리자 | 관리자 로그인 API·관리자 API 토큰 검사 | 미확인 | 미확인 | 미확인 | 구현·테스트 통과, PR 전 (`feature/admin-auth`) | `admin/`, `global/security/` |
| 미확인 | 상품 | 상품 API (고객 조회 2개, 관리자 등록·수정·삭제 3개)·local 기본 상품 | A | 11.26 ※ | 11.27 ※ | 완료 (PR #11 `dev` 머지) | `product/` |
| 미확인 | 상품 | 관리자용 상품 목록·상세 조회 API | A | 11.27 ※ | 11.27 ※ | 완료 (PR #16 `dev` 머지) | `product/` |
| 미확인 | 상품 | 고객·관리자 상품 화면 | A | 11.27 ※ | 미확인 | 구현·확인 완료, PR 전 (`feature/product-ui`) | `frontend/src/` 상품 화면 |

※ WBS 번호·담당·계획 일정이 확인되지 않아 실제 작업일을 적었습니다.

상세 일정은 팀 확정 후 추가합니다.

---

## 12. 심화 과제

기본 기능을 끝낸 뒤 시간 여유가 있으면 진행할 후보입니다. 진행 여부와 범위는 미정입니다.

| 후보 | 내용 | 상태 |
|---|---|---|
| 상품 이미지 | `image_path`를 활용한 원두 이미지 등록·표시 | ⬜ 미정 |
| 통계 | 관리자용 판매 통계 (일별·월별 매출, 많이 팔린 원두 Top 3 등) | 🟨 API·화면 구현 (`feature/admin-stats`, 담당 A, 리뷰 전) ([7-8](#7-8-관리자-통계-api-심화)) |
| 배포 | 백엔드·프론트 외부 배포 | 🟨 |
| 주문 검색·페이지네이션 | 이메일·주소 일부 검색, 배송일 기간 검색, 10개씩 페이지 | 🟨 |
| 비즈니스 로직 테스트 자동화 | 14시 배송 그룹 분리·주문 병합 단위 테스트, 경계값 테스트 (JUnit5 + Mockito) | 🟨 리뷰 전 (`feature/order-domain-test`) |

### 비즈니스 로직 단위 테스트 (주문 생성)

핵심 규칙인 **"오후 2시 전후 배송 그룹 분리"**와 **"같은 이메일·배송 그룹·주소 주문 병합"**을 DB 없이 검증합니다. Repository는 Mockito Mock, 현재 시각은 `Clock.fixed`로 고정합니다.

| 테스트 | 종류 | 검증 내용 |
|---|---|---|
| `DeliveryDateCalculatorTest` (15개) | 순수 단위 + 경계값 | `@ParameterizedTest` 표로 00:00:00 / 13:59:59 / 13:59:59.999999999 / **14:00:00** / 14:00:00.000000001 / 14:00:01 / 23:59:59.999999999, 월말·연말·윤년 날짜 넘김 |
| `OrderServiceTest` (12개) | JUnit5 + Mockito | 경계 시각별 배송일, **13:59:59 주문과 14:00:00 주문은 같은 이메일·주소여도 병합되지 않음**, 13:00과 13:59:59 주문은 병합, **전날 15:00 주문과 다음 날 09:00 주문은 배송일이 같아 병합**, 같은 상품 수량 합산·단가 스냅샷 유지, 주소 앞뒤 공백 무시, 요청 내 중복 상품 합산, 없는·삭제 상품 404 |
| `OrderMergeTest` (6개) | 순수 도메인 (Spring·DB·Mock 없음) | `Order.merge_from`: 같은 상품 수량 합산, 새 상품 줄 추가(스냅샷 복사), 가격이 바뀌어도 기존 단가 유지, 총액 재계산, 기존 주문 정보 유지, 취소된 주문에는 병합 불가(409) |

- 14시 판단을 `isBefore` → `!isAfter`로 일부러 틀리게 바꾸면 경계값 테스트 4개가 실패하는 것을 확인했습니다. (테스트가 실제로 버그를 잡는지 확인, 원래 코드로 되돌림)
- 병합 대상 조회 조건(이메일·주소·상태)의 쿼리 자체는 DB가 필요해 이 단위 테스트 범위 밖입니다. 통합 테스트 `OrderApiTest`가 다른 주소·14시 이후·취소된 주문은 병합하지 않는 것을 확인합니다. (다른 이메일 조건은 통합 테스트에도 아직 없음)

---

## 13. 실행·검증 방법

### 필요 환경

- **Java 21** — 설치돼 있지 않으면 첫 빌드 때 Gradle toolchain(foojay resolver)이 자동으로 내려받습니다.
- **Node.js 22.22 이상** (react-router 8 요구 사항)

### 백엔드 (Windows PowerShell)

```powershell
cd backend
Copy-Item config\local-db.properties.example config\local-db.properties   # 최초 1회, 비밀번호 수정
.\gradlew.bat build     # 빌드 + 테스트 (test 프로필, H2 인메모리, 테스트 전용 관리자 비밀번호 사용)
.\gradlew.bat bootRun   # local 프로필로 실행 (기본 프로필). 관리자 비밀번호는 admin
```

- **로컬 기본 관리자 비밀번호는 `admin`입니다.** local 프로필은 `ADMIN_PASSWORD`가 없으면 이 값을 사용합니다. 다른 값을 쓰려면 실행 전에 `$env:ADMIN_PASSWORD = "<원하는 값>"`을 설정합니다. 환경변수를 빈 값이나 공백만 있는 값으로 명시하면 설정 검증에 실패할 수 있습니다.
- local 프로필로 처음 실행하면(상품 테이블이 비어 있으면) **기본 상품 4개가 자동으로 등록**됩니다. ([7-6](#7-6-상품-api))
- local 외 프로필에서 `ADMIN_PASSWORD`가 없거나 비어 있으면 `APPLICATION FAILED TO START`와 함께 `환경변수 ADMIN_PASSWORD 를 설정한 뒤 서버를 시작하세요.` 메시지가 나오고 실행이 중단됩니다.

관리자 로그인 확인 예시 (PowerShell, 서버 실행 중)

```powershell
$login = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/admin/login -ContentType 'application/json' -Body '{"password":"admin"}'
Invoke-WebRequest -Uri http://localhost:8080/api/admin/orders -Headers @{ Authorization = "Bearer $($login.token)" }   # 관리자 API 미구현이라 현재는 404 (토큰 없으면 401)
```

| 항목 | 값 |
|---|---|
| 접속 주소 | http://localhost:8080 (API가 아직 없어 `/`는 404가 정상) |
| H2 파일 위치 | `backend/data/bean-order.mv.db` (`backend` 폴더에서 실행 기준, Git 제외) |
| DB 비밀번호 | `backend/config/local-db.properties`의 `LOCAL_DB_PASSWORD` (Git 제외). H2 파일 DB는 처음 만들 때의 비밀번호로 고정됩니다. |

### 프론트엔드 (Windows PowerShell)

```powershell
cd frontend
npm install
Copy-Item .env.example .env.local   # 처음 한 번: VITE_API_BASE_URL 설정 (이미 있으면 생략)
npm run dev     # 개발 서버
npm run build   # 프로덕션 빌드 (frontend/dist)
```

| 경로 | 화면 |
|---|---|
| http://localhost:5173/ | `/customer`로 이동 |
| http://localhost:5173/customer | 고객 상품·주문 |
| http://localhost:5173/admin/login | 관리자 로그인 (백엔드 실행 필요) |
| http://localhost:5173/admin/products | 관리자 상품 관리 (로그인 필요) |
| http://localhost:5173/admin/orders | 관리자 주문 관리 (로그인 필요) |
| http://localhost:5173/admin | 로그인 상태면 `/admin/products`, 아니면 `/admin/login` |
| http://localhost:5173/ui-guide | 공통 UI 확인 화면 (`npm run dev`에서만, 예시 데이터) |
| 그 외 경로 | 404 안내 (`/admin/*`는 관리자 레이아웃 안에서 표시) |

포트 5173은 `strictPort`로 고정되어 있어, 사용 중이면 다른 포트로 넘어가지 않고 실행이 실패합니다.

### 환경 세팅 검증 결과 (2026-11-26, Windows 11)

| 항목 | 결과 |
|---|---|
| `gradlew.bat clean build` | 성공 |
| 테스트 (test 프로필, H2 인메모리) | 4개 통과 — 컨텍스트 로드, 인메모리 H2 연결, 테스트 엔티티 저장·조회, 시간대 Asia/Seoul |
| local 프로필 실행 | 포트 8080 기동, `jdbc:h2:file:./data/bean-order` 연결 |
| 검증용 엔티티 분리 | 앱 jar에 포함되지 않음, local DB에 `db_check` 테이블 없음 |
| `npm run build` / `npm run lint` | 성공 |
| 개발 서버 | 포트 5173 기동 |
| 라우팅 | 직접 URL 진입, 메뉴 이동, `/` → `/customer`, `/admin`·임의 경로 404 확인 |

### 공통 모듈 검증 결과 (WBS 2.3, 2026-11-26)

테스트 전용 컨트롤러(`src/test/.../global/support`)와 MockMvc로 검증했습니다. 이 컨트롤러는 운영 jar에 포함되지 않습니다.

| 항목 | 결과 |
|---|---|
| `gradlew.bat clean build` | 성공, 테스트 29개 통과 (기존 4개 + 공통 응답·예외 18개 + CORS 7개) |
| 성공 응답 | DTO·목록이 `success`/`data` 없이 그대로 반환, 생성 201, 삭제 204·빈 본문 |
| 입력 오류 | DTO 검증·잘못된 JSON·본문 누락·타입 오류·필수 파라미터 누락·파라미터 검증 실패 모두 400 `INVALID_INPUT` |
| 업무 예외 | 404 `PRODUCT_NOT_FOUND`, 409 `ORDER_STATUS_CONFLICT` |
| 예상하지 못한 예외 | 500 일반 메시지, 응답에 SQL·비밀번호·예외 클래스명 없음, 서버 로그에 원인 기록 |
| 프레임워크 상태 보존 | 405(`Allow` 헤더 포함)·415·없는 경로 404 유지 |
| CORS (MockMvc) | 허용 Origin 실제 요청·preflight 헤더 확인, 비허용 Origin·메서드·헤더는 403이고 허용 헤더 없음, credentials 헤더 없음 |
| CORS (실제 서버) | `CORS_ALLOWED_ORIGINS`에 추가한 배포 주소 preflight 허용, 목록에서 빠진 Origin 403 |
| 운영 jar | 테스트 컨트롤러 미포함 확인 |
| 프론트·백엔드 연동 | **미확인** (브라우저에서 실제 API 호출은 하지 않음) |

### 공통 엔티티 검증 결과 (WBS 2.4, 2026-11-26)

test 프로필 H2 인메모리 DB와 `EntityManager`로 검증했습니다. 물리 삭제 규칙은 테스트 DB에서만 확인했습니다.

| 항목 | 결과 |
|---|---|
| `gradlew.bat clean build` | 성공, 테스트 48개 통과 (기존 29개 + 상품 7개 + 주문 12개) |
| 상품 저장·조회 | ID 자동 생성, 필드 재조회 일치, `origin` 문자열 저장, 신규 `isDeleted=false` |
| Auditing | 생성 시 `createdAt`·`updatedAt` 기록, 수정 시 `updatedAt`만 갱신 (테스트용 `Clock`으로 1시간 이동, sleep 없음) |
| 주문·상세 | `PERSIST` cascade로 상세 함께 저장, flush·clear 후 재조회, FK 연결, `status` 문자열 저장·기본 `ORDERED` |
| 금액 | 항목 금액·총액 계산, `Integer.MAX_VALUE × 2`도 오버플로 없음 |
| 스냅샷 | 상품 이름·가격 변경 후에도 상세의 `productName`·`orderPrice` 유지 |
| 논리 삭제 | 상품 삭제 플래그 후에도 주문 상세의 상품 참조 유지 |
| FK 삭제 규칙 | DB 메타데이터 `order_id`=CASCADE, `product_id`=RESTRICT. 주문 행 삭제 시 상세 함께 삭제, 상세가 참조하는 상품 삭제는 차단 |
| 입력 조건 | 가격·수량 0·음수, 필수 값 누락 시 `INVALID_INPUT` |
| JPQL | 엔티티 이름 `Order`로 조회 가능 |
| local 프로필 실행 | `ddl-auto=update`로 세 테이블 생성, FK 삭제 규칙 동일 확인 (기존 데이터 삭제 없음) |

### 관리자 인증 검증 결과 (`feature/admin-auth`, 2026-11-26, Windows 11)

실제 Spring Security 필터 체인을 포함한 MockMvc(`springSecurity()`)와 실제 내장 Tomcat(RANDOM_PORT)으로 검증했습니다. 관리자 업무 API가 아직 없어 `src/test`에만 있는 테스트 컨트롤러(`/api/admin/test-support/items`)로 보호 동작을 확인했습니다.

| 항목 | 결과 |
|---|---|
| `gradlew.bat test` | 성공, **테스트 87개 통과** (기존 48개 + 관리자 인증 39개). 기존 CORS·공통 예외 테스트도 보안 필터 포함으로 바꿔 통과 |
| 로그인 성공 | 200, 43자 URL-safe `token`, `success`/`data`/`password` 없음, 응답에 비밀번호 문자열 없음 |
| 비밀번호 불일치 | 대소문자 다름·앞뒤 공백·일부 누락 포함 401 `UNAUTHORIZED` |
| 입력 오류 | 누락·`null`·빈 문자열·공백·탭/줄바꿈, 숫자·boolean·배열·객체·실수, 잘못된 JSON·`null` 본문·빈 본문 모두 400 `INVALID_INPUT`. `text/plain`은 415 유지 |
| 잘못된 설정 시 시작 실패 | test 프로필에서 `app.admin.password`를 빈 값·공백으로 명시하거나 TTL `0s`·`-1m`, 최대 토큰 0을 지정하면 시작 실패. 오류 메시지·로그에 비밀번호 값 없음. local에서 `ADMIN_PASSWORD`를 생략하면 기본값 `admin`을 사용하므로 이 실패 조건에 해당하지 않음 |
| 인증 없는 관리자 접근 | `/api/admin`, `/api/admin/`, 없는 관리자 경로, `GET /api/admin/login`, `POST /api/admin/login/extra`·`/api/admin/login/`, 일반 `OPTIONS` 모두 401. 컨트롤러 실행 0회 |
| 잘못된 토큰·헤더 | 13가지 형식(빈 값, `Bearer`만, 공백 두 칸, `Basic`, 토큰 단독, 변조·미발급 토큰 등)과 헤더 2개 → 401. 쿼리·본문 토큰 무시 |
| 유효 토큰 | 200 (`bearer` 소문자도 허용) |
| 만료 경계 | 시계 이동: TTL−1ns 유효, TTL 정각 401, 시계를 되돌려도 만료 토큰 재사용 불가 |
| 로그인 두 번 | 두 토큰 모두 유효, 서로 다름, 각자 만료 시각 적용 |
| 고객 API | 토큰 없이·잘못된 토큰이 있어도 200. 없는 `/api/products`·`/api/orders` 404, 405 유지 |
| 인증 후 업무 오류 | 400·404(`PRODUCT_NOT_FOUND`·`RESOURCE_NOT_FOUND`)·405·409·500 원래 상태 유지. 실제 서버에서 컨테이너 오류 처리(`sendError(409)`)도 409 유지 |
| CORS | `Authorization` 포함 preflight 200(관리자 경로·로그인), 401 응답에 `Access-Control-Allow-Origin` 포함, 비허용 Origin은 유효 토큰이 있어도 403, 다른 미허용 헤더(`x-custom-header`)는 기존대로 403 |
| 토큰 저장소 | 1000개 발급 중복 없음, 만료 정리, 상한 초과 시 오래된 토큰 제거, 8스레드 동시 발급에서 상한 유지 |
| 보안 구성 | 토큰 필터가 필터 체인에 1번만 등록(빈 아님), 기본 사용자 없음, `Set-Cookie` 없음, 로그에 비밀번호·토큰·생성 비밀번호 출력 없음 |
| 실행 jar (local 프로필, 인메모리 DB로 수동 확인) | `ADMIN_PASSWORD` 없이 실행 시 기본 비밀번호 `admin` 로그인 200, `1` 등 다른 값 401. 명시적 비밀번호 설정 실행 기록: 잘못된 비밀번호 401, 로그인 토큰 43자, 토큰 없는 `/api/admin/orders` 401 + CORS 헤더 + `WWW-Authenticate`, 토큰 있으면 404(API 미구현), preflight 200, `/api/products` 404, 로그에 비밀번호·토큰 없음 |
| 프론트·백엔드 연동 | **미확인** (React 로그인 화면 미구현) |

### 상품 API 검증 결과 (`feature/product-api`, PR #11, 2026-11-27, Windows 11)

실제 Spring Security 필터 체인을 포함한 MockMvc(`springSecurity()`)로 검증했습니다. 관리자 API는 테스트에서 `POST /api/admin/login`으로 받은 토큰을 붙여 호출합니다.

| 항목 | 결과 |
|---|---|
| `gradlew.bat clean build` | 성공, **테스트 115개 통과** (기존 95개 + 상품 API 16개 + 기본 상품 등록 4개). 주문 생성 DTO·배송일 계산(PR #10) 반영 후 기준 |
| 고객 조회 | 목록에서 삭제 상품 제외, `isDeleted` 필드 없음. 상세는 삭제·없는 상품 404 `PRODUCT_NOT_FOUND` |
| 등록 | 201, 생성된 상품 반환(`isDeleted`·`createdAt`·`updatedAt` 포함). 빈 이름·가격 0·`origin` 누락·없는 `origin` 값은 400 `INVALID_INPUT`이고 저장 안 됨 |
| 수정 | 200, 전체 교체 (빠진 `description`·`imagePath`는 `null`). 삭제 상품 404, 음수 가격 400 |
| 삭제 | 204 빈 본문, DB 행은 남고 `isDeleted=true`. 이후 고객 목록·상세에서 사라짐. 재삭제·없는 상품 404 |
| 관리자 인증 | 토큰 없이 관리자 API 3개(등록·수정·삭제) 모두 401 `UNAUTHORIZED`이고 데이터 변경 없음, 미발급 토큰 401이고 삭제 안 됨, 고객 API는 토큰 없이 200 |
| 기본 상품 등록 | 비어 있을 때만 4개 등록, 두 번 실행해도 중복 없음, 기존 상품이 있으면 등록 안 함, test 프로필에서 빈 등록 안 됨 |
| 기존 테스트 수정 | `AdminAuthIntegrationTest`의 "없는 공개 경로 404" 확인 경로를 `/api/products`(이제 존재) → `/api/not-existing-path`로 변경 |
| local 프로필 실행·Postman | 기본 상품 4개 자동 등록, 고객 조회, 토큰 없이 401, 로그인 후 등록·수정·삭제, 삭제 후 고객 404·재삭제 404, 잘못된 입력 400, 재시작 후 삭제 유지 확인 |
| 프론트·백엔드 연동 | **미확인** (상품 화면 미구현) |

### 관리자용 상품 목록·상세 조회 검증 결과 (`feature/admin-product-query`, 2026-11-27, Windows 11)

| 항목 | 결과 |
|---|---|
| `gradlew.bat clean build` | 성공, **테스트 125개 통과** (기존 122개 + 관리자 상품 조회 3개). 관리자 주문 취소·삭제(PR #14)·공통 레이아웃(PR #13)·관리자 로그인 화면(PR #15) 반영 후 기준 |
| 관리자 목록 | 200, 삭제 상품 포함 `productId` 오름차순, `isDeleted`·`createdAt`·`updatedAt` 포함 |
| 관리자 상세 | 200, 삭제된 상품도 조회(`isDeleted: true`). 없는 상품 404 `PRODUCT_NOT_FOUND` |
| 삭제 후 | 고객 상세 404, 관리자 상세 200 + `isDeleted: true` |
| 관리자 인증 | 토큰 없이 목록·상세 포함 관리자 API 5개 모두 401 |
| local 프로필 실행·Postman | 관리자 목록에 삭제 상품 포함(`isDeleted: true`)·ID 오름차순, 관리자 상세에서 삭제 상품 200·없는 상품 404, 같은 상품이 고객 목록·상세에서는 숨겨짐(404), 토큰 없이 관리자 목록·상세 401 확인 |

### 상품 화면 검증 결과 (`feature/product-ui`, 2026-11-27, Windows 11)

백엔드는 local 프로필 + 인메모리 DB(`--spring.datasource.url=jdbc:h2:mem:...`)로, 프론트는 `npm run dev`로 실행해 브라우저에서 확인했습니다. 프론트에는 자동 테스트 도구가 없습니다.

| 항목 | 결과 |
|---|---|
| `npm run lint` | 경고 0 |
| `npm run build` | 성공 |
| 고객 `/customer` | 기본 상품 4개 카드 표시, 이미지 경로 없음 → "이미지 준비 중". 서버가 꺼져 있으면 오류 안내 + "다시 시도"로 복구 |
| 관리자 로그인 | 미로그인 상태로 `/admin/products` 접근 시 `/admin/login`으로 이동, 로그인 후 상품 표 표시 |
| 관리자 등록 | 빈 값 제출 시 상품명·가격·원산지 오류 표시(서버로 보내기 전에 화면에서 막음), 정상 입력 시 등록 안내와 목록 반영 |
| 관리자 수정 | 기존 값이 채워진 모달에서 가격 변경 → 목록 반영 |
| 관리자 삭제 | 확인 창 → 삭제 안내, 표에 "삭제됨"·"변경 불가" 표시, 같은 상품이 고객 화면에서 사라짐 |
| 모바일 375px | 고객·관리자 화면 모두 페이지 가로 스크롤 없음, 관리자 표만 가로 스크롤 |

### 주문 화면 검증 결과 (`feature/order-create-front`, 2026-11-30, macOS)

백엔드는 local 프로필, 프론트는 `npm run dev`로 실행해 브라우저에서 확인했습니다. 프론트에는 자동 테스트 도구가 없습니다.

| 항목 | 결과 |
|---|---|
| `npm run lint` | 경고 0 |
| `npm run build` | 성공 |
| 장바구니 | 담기 → 1줄·수량 1, 같은 상품 다시 담기 → 수량 2(줄 추가 없음), 수량 1에서 − 비활성화, 삭제·합계 갱신, 모두 삭제 시 빈 안내 |
| 주문 폼 검증 | 빈 장바구니면 주문하기 비활성화. 빈 값·이메일 형식·공백만·우편번호 5자리 오류를 서버로 보내기 전에 표시, Enter로 제출 |
| 주문 생성 | `POST /api/orders` 201, 15시대 주문 → 배송 예정일 다음 날(12월 1일), 결과 안내 후 장바구니·입력칸 초기화 |
| 주문 병합 | 같은 이메일 + 앞뒤 공백 붙인 같은 주소로 재주문 → "기존 주문에 합쳐졌습니다", 같은 주문 번호·상품 합산 |
| 서버 오류 | API 직접 호출로 400 `INVALID_INPUT`·404 `PRODUCT_NOT_FOUND` 응답 확인. 화면 표시는 브라우저에서 `fetch`를 임시로 바꿔 404·연결 실패를 흉내 내 확인 (오류 문구 표시, 장바구니·입력값 유지) |
| 모바일 375px | 상품 → 장바구니 → 주문 폼 세로 배치, 페이지 가로 스크롤 없음, 주문 후 결과 안내로 포커스·화면 이동 |

### 관리자 통계 API 검증 결과 (`feature/admin-stats`, 2026-11-30, Windows 11)

| 항목 | 결과 |
|---|---|
| `gradlew.bat clean build` | 성공, **테스트 188개 통과** (기존 171개 + 통계 17개). 주문 비즈니스 로직 테스트(PR #28) 반영 후 기준 |
| 요약 | 취소 주문 제외, 주문 후 상품 가격을 올려도 주문 당시 가격으로 매출 계산, 배송 중 주문도 매출에 포함, 오늘 배송 집계(취소 제외), 기간 없으면 최근 30일, 주문 없는 기간은 0 |
| 일별·월별 | 주문 없는 날·달을 0으로 채움, 월별은 항상 12개 |
| 많이 팔린 원두 | 수량 → 매출 순 정렬, 취소 주문 제외, `limit` 적용, 삭제된 상품은 `isDeleted: true`로 포함, 주문 없는 기간은 빈 목록 |
| 입력 검사·인증 | 잘못된 기간·날짜 형식·`limit`·`year` 400, 토큰 없이 4개 API 모두 401 |
| 실행 서버 (local 프로필 + 인메모리 DB) | 주문 생성 API로 주문 3건 생성 후 요약(매출 59,000·주문 3·평균 19,666·수량 9)·일별 30일·월별 12개월·Top 3(수량 같으면 매출 큰 순) 확인, 토큰 없이 401, 잘못된 기간 400 |

### 관리자 통계 화면 검증 결과 (`feature/admin-stats`, 2026-11-30, Windows 11)

백엔드는 local 프로필 + 인메모리 DB로, 프론트는 `npm run dev`로 실행해 브라우저에서 확인했습니다. 주문 생성 API로 주문 4건을 만들고 1건을 취소했습니다.

| 항목 | 결과 |
|---|---|
| `npm run lint` / `npm run build` | 경고 0 / 성공 (관리자 주문 화면 PR #23 반영 후 기준) |
| 접근 제한 | 로그인하지 않거나 토큰이 무효하면 `/admin/stats` → `/admin/login`으로 이동, 관리자 메뉴에 "통계" 표시 |
| 숫자 카드 | 총매출 59,000원·주문 3건·평균 19,666원·판매 수량 9개 (취소 1건 제외, API 값과 일치) |
| 기간 선택 | 최근 7일로 바꾸면 기간 문구·일별 막대(7개)가 바뀜, 선택한 버튼 표시(`aria-pressed`) |
| Top 3·주문 상태 | 수량이 같은 두 상품은 매출 큰 순, 주문 상태 주문 완료 3·취소 1 |
| 월별 매출 | 올해 11월 막대 표시, 이전 해로 이동하면 "판매가 없습니다" 안내 |
| 화면 폭 | 중간 폭에서 숫자 카드 2×2, 일별 날짜 글자가 잘리지 않음, 페이지 가로 스크롤 없음 |
| 한계 | 주문 생성 API는 오늘 날짜로만 주문을 만들어, 여러 날짜에 걸친 그래프는 자동 테스트(StatsApiTest)로만 확인 |

---

## 14. 남은 결정 사항

### 14-1. 미확정 정책

| 항목 | 현재 상태 |
|---|---|
| 관리자 인증 방식 | 비밀번호(`ADMIN_PASSWORD`) → 서버 메모리 불투명 Bearer 토큰으로 **구현** (리뷰 전). React 로그인 화면 구현 (리뷰 전) |
| 프론트 관리자 토큰 저장 위치 | **미확정**. 이번 구현은 `sessionStorage` 선택 (XSS에 안전하지 않음, 팀 최종 정책 아님) |
| 관리자 토큰 유효 시간 | **미확정** (임시 1시간, `app.admin.token-ttl`로 변경 가능) |
| 관리자 토큰 최대 보관 수와 초과 시 처리 | **미확정** (임시 100개, 초과 시 가장 오래된 토큰 제거) |
| 관리자 로그아웃(서버 토큰 폐기) API | 명세에 없어 **미구현** (프론트에서 토큰 삭제만 가능) |
| 로그인 실패 횟수 제한(무차별 대입 방지) | **미확정·미구현** |
| 배포 환경의 `ADMIN_PASSWORD` 관리 방법·공유 채널 | **미확정** |
| 여러 서버 인스턴스 운영 시 토큰 저장소 공유 | **미확정** (현재 단일 서버 메모리) |
| 정확히 14:00:00에 접수한 주문의 배송 그룹 | **미확정** |
| 팀원 역할 분담·세부 일정 | 이 문서에 미반영 |
| 주문 오류 코드 (`ORDER_NOT_FOUND`, `ORDER_STATUS_CONFLICT`) | **제안 상태** (코드에 반영, 팀 확정 필요) |
| 삭제된 상품을 주문 상세에 담는 것을 엔티티에서 막을지, 서비스에서 막을지 | **미확정** (현재 엔티티는 막지 않음. 주문 생성 구현 시 삭제 상품 제외 필요) |
| 삭제된 상품 수정·재삭제 응답 | **임시 404** `PRODUCT_NOT_FOUND` (409 등 다른 코드로 할지 팀 확정 필요) |
| 상품 목록 정렬·페이지 나누기 | **임시** `productId` 오름차순, 페이지 나누기 없음 |
| 상품 수정 방식 | **확정** `PUT` 전체 교체 (노션 API 명세 표와 일치, 빠진 선택 필드는 `null`) |
| 기본 상품 목록 (이름·가격·설명·이미지) | **임시** 4개 ([7-6](#7-6-상품-api)), 이미지 포함 (`frontend/public/images/products/`, PR #27) |
| 주문 상태 전환 메서드 (취소·배송 시작·배송 완료) | **미구현** (전환 규칙 확정 후 추가) |
| `status` DB 기본값·가격·수량 DB CHECK 제약 추가 여부 | **미확정** (현재 애플리케이션에서만 보장) |
| WBS 2.4 담당·일정 | 미확인 |

### 14-2. 명세 보완 필요 사항

| 항목 | 현재 문서 내용 | 문제 | 제안 | 확정 여부 |
|---|---|---|---|---|
| 주문 생성 Method | `GET /api/orders` → 201 | `GET`은 조회용이라 주문 저장에 맞지 않고, 201과도 어긋남 | `POST /api/orders` + 201 | `POST` + 201로 구현 (PR #20, [7-7](#7-7-주문-생성-api)), 노션 수정은 미반영 |
| 장바구니 설명 | 주문 생성 항목에 장바구니 이동·프론트 state 보관 설명 | 화면 이동(React 라우팅)과 주문 생성 API가 한 항목에 섞여 있음 | 장바구니는 프론트 라우팅·state, API는 주문 저장만 담당 | 제안대로 구현 (장바구니는 `/customer` 페이지 state, [7-7](#7-7-주문-생성-api)), 노션 수정은 미반영 |
| 상품 목록 조회 예시 | `userId`, `grade`, `attendanceItems` 등 출결 템플릿 예시 | 예시 전체가 카페 상품과 무관한 템플릿 잔존 | ERD 기준 상품 필드(`productId`, `productName`, `price`, `origin` 등)로 교체 | 코드는 ERD 기준으로 구현 ([7-6](#7-6-상품-api)), 노션 수정은 미반영 |
| 상품 상세·등록·수정·삭제 | 요청·응답 필드 표가 비어 있음 | 계약이 정해지지 않음 | ERD 기준 필드로 작성 | 코드는 ERD 기준으로 구현 ([7-6](#7-6-상품-api)), 팀 확인 필요 |
| 관리자용 상품 목록·상세 | 팀 표에 추가됨 (`GET /api/admin/products`, `/{productId}`) | 이전 API 목록(상품 5개)에 없었음 | 상품 7개로 목록 갱신 | 목록에 반영, 구현 완료 (PR #16) |
| 주문 6개 상세 예시 | `userId`, `name`, `grade`, `phoneNumber`, `birth` 등 | 예시 전체가 다른 서비스 템플릿이며 카페 주문 필드(`email`, `address`, `zipcode`, 주문 상품·수량)가 없음 | ERD 기준 주문 필드로 교체 | 미확정 |
| 상세 Status 표 | 공통 200/400 틀 | 상단 성공 코드(201·204)와 불일치, 404·409 누락 | 성공 코드를 상단과 맞추고 400·404·409 오류 코드 명시 | 미확정 |
| 삭제 플래그 이름 | 명세 `is_delete`, ERD `is_deleted` | 이름 불일치 | DB는 ERD `is_deleted`, JSON은 `isDeleted`로 통일 | 코드는 제안대로 구현 (DB `is_deleted`, JSON `isDeleted`). 노션 API 명세 표도 `is_deleted`로 수정됨 (상품 상세 페이지는 미확인) |
| 고객 이메일별 주문 조회 | 최신 API 목록에 없음 | 범위에서 제외한 것인지 누락인지 불명 | 팀 확인 | 미확정 |
| 오류 코드 | 상품 예시 `PRODUCT_NOT_FOUND`만 있음 | 주문 관련 오류 코드 없음 | `ORDER_NOT_FOUND`(404), `ORDER_STATUS_CONFLICT`(409) | 미확정 (제안) |
| 관리자 로그인 응답 형식 | 노션 예시는 `success`/`data` 래퍼 | 팀 결정(래퍼 없이 실제 데이터 반환)과 불일치 | 팀 결정 유지: 성공 `{"token":"..."}`, 실패 `{"code","message"}`. 노션 예시 수정 필요 | 코드는 팀 결정 기준으로 구현, 노션 수정은 미반영 |
| 관리자 토큰 형식·유효 시간 | Bearer 토큰만 지정, JWT·만료 시간 언급 없음 | 토큰 방식·수명 불명 | 서버 메모리 불투명 토큰, 임시 1시간 ([7-5](#7-5-관리자-인증)) | 임시 (팀 확정 필요) |
