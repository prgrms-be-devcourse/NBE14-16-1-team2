# ☕ Null 위한 Coffee

Spring 기반 상품 CRUD와 React 고객·관리자 화면을 구현한 원두 주문 서비스입니다. 이메일 기반 주문과 14시 기준 배송 그룹·주문 병합을 제공하며, 통계·실시간 알림·클라우드 배포로 기능을 확장했습니다.

**NBE14-16-1-team2** · [서비스 바로가기](https://nullcoffee.cucl.store) · [API 안내](docs/api.md) · [ERD·설계](docs/architecture.md) · [개발 가이드](docs/development.md)

## 프로젝트 소개

소규모 카페가 온라인으로 원두 주문을 받고, 배송 그룹별로 주문을 모아 처리하는 상황을 바탕으로 만들었습니다. 고객은 회원가입 없이 이메일과 배송지만 입력해 주문하고, 관리자는 상품·주문·배송 상태를 관리합니다.

| 항목 | 내용 |
|---|---|
| 프로젝트 목표 | Spring CRUD·DB 연동·React 화면 구현과 GitHub PR 기반 협업 경험 |
| 과제 기간 | 2026.11.26 09:00 ~ 2026.12.03 18:00 |
| 발표 일정 | 2026.12.03 14:00 ~ 15:30 |
| 구성 | Spring Boot API + React 고객·관리자 화면 + H2 |
| 과제 기준 | [1차 프로젝트: 카페 메뉴 관리 서비스](https://app.notion.com/p/1-0c415a01205483dfb708019cb6b6f184) |

아래 내용은 실제 구현 범위이며, 상세 설정·API 계약은 `docs/`에서 확인할 수 있습니다.

## 팀원 및 역할

| 팀원 | 담당 역할 |
|---|---|
| 김재이 | 고객 주문·주문 병합·도메인 테스트 |
| 김채운 | 공통 환경·관리자 인증·배포·실시간 알림 |
| 이동훈 | 관리자 주문 관리·배송 처리·검색 및 페이징 |
| 이인규 | 상품 관리·고객 상품 조회·통계 대시보드 |

## 주요 기능

### 기본 기능

| 요구사항 | 구현 내용 | 관련 화면·코드 |
|---|---|---|
| 카페 메뉴 CRUD | 원두 등록·조회·전체 수정·논리 삭제 | `/admin/products`, `product` 도메인 |
| 데이터베이스 연동 | Spring Data JPA + H2, 상품·주문·주문 상세 관계 매핑 | [ERD·설계](docs/architecture.md) |
| React 고객 앱 | 상품 선택 → 장바구니 → 이메일·배송지 입력 → 주문 결과 | `/customer` |
| React 관리자 앱 | 비밀번호 로그인, 상품·주문 관리, 토큰 기반 API 보호 | `/admin/login`, `/admin/products`, `/admin/orders` |
| 이메일 기반 고객 구분 | 별도 회원가입 없이 이메일로 주문자 구분 | `POST /api/orders` |
| 배송 그룹·주문 병합 | 14시 기준 배송 예정일 계산, 동일 배송 그룹 주문 병합 | `order` 도메인 |

상품 삭제는 판매 중단을 의미하며, 과거 주문의 상품 참조를 보존하기 위해 행을 지우지 않습니다. 주문 삭제와의 차이는 아래 핵심 설계에서 설명합니다.

### 심화 기능

| 과제 | 구현 방식 | 범위·확인 사항 |
|---|---|---|
| 클라우드 배포 | Railway에 Spring Boot·H2, Vercel에 React 배포 | 운영 소스 브랜치와 실제 배포 커밋을 별도로 확인 |
| 커스텀 도메인·HTTPS | `nullcoffee.cucl.store` 연결 | HTTPS 서비스 제공 |
| 통계 대시보드 | 요약·일별·월별 집계, 많이 팔린 원두 Top 3, 상태별 주문 수 | 주문 당시 단가 기준, 취소 주문은 금액 집계에서 제외 |
| 검색·페이지네이션 | 서버에서 기본 10개씩 조회, 상태·이메일·주소·배송 예정일 기간 검색 | 과제 예시의 상품명·주문일 검색은 현재 제공하지 않음 |
| 관리자 실시간 알림 | Bearer 인증을 적용한 SSE, 재접속·중복 방지·토큰 만료 처리 | 관리자 로그인 상태면 고객·관리자 화면에서 표시 |
| 외부 알림·비동기 큐 | Discord 웹후크 + Spring 내부 이벤트 + 용량 제한 메모리 작업 큐 | `DISCORD_WEBHOOK_URL` 설정 시 전송. 영속 분산 브로커는 사용하지 않음 |
| 도메인·경계값 테스트 | 배송 그룹·주문 병합 단위 테스트, DB 통합 테스트 | 13:59:59·14:00:00과 직전·직후, 월말·연말·윤년 등 검증 |

알림 큐는 서버 재시작 시 작업을 보존하지 않고 여러 서버 사이에 공유되지 않습니다. 상세 동작과 테스트 방법은 [실시간 주문 알림](docs/order-notifications.md)을 참고하세요.

## 주요 화면

> 관리자 통계·주문·상품 관리·알림 이미지는 로컬 데모 환경에서 촬영했습니다. 주문 정보와 통계 수치는 가상 데이터입니다.

### 원두 상품·장바구니

![원두 상품 카드와 상품을 담은 장바구니 화면](docs/images/customer-products.jpg)

원두를 골라 장바구니에 담고, 이메일과 배송지를 입력해 주문합니다.

### 관리자 상품 관리

![원두 상품 목록과 상품 등록·수정·삭제 기능](docs/images/admin-products.jpg)

원두 상품을 등록·수정하고, 삭제한 상품을 고객 화면에서 숨깁니다.

### 관리자 주문 관리

![상태·이메일·주소·배송 예정일 검색 조건과 주문 목록](docs/images/admin-orders.jpg)

주문을 조건별로 검색하고 10건씩 조회합니다. 주문 상세 확인과 상태에 따른 수정·취소, 주문 삭제를 지원합니다.

### 관리자 통계 대시보드

![총매출·주문 수·평균 주문 금액·배송 예정 건수와 일별 매출 그래프](docs/images/admin-stats.jpg)

최근 30일의 매출·주문 현황과 일별 매출 그래프입니다. 통계 화면에서는 많이 팔린 원두 Top 3와 월별 매출도 조회할 수 있습니다.

### 관리자 주문 상세

![주문 상태·배송 정보와 주문 당시 상품명·단가·수량·합계](docs/images/admin-order-detail.jpg)

배송 정보와 주문 당시 상품명·가격을 확인합니다.

### 관리자 로그인

![관리자 비밀번호 로그인 화면](docs/images/admin-login.jpg)

로그인 후 상품·주문·통계 관리 화면을 이용할 수 있습니다.

### 실시간 주문 알림

![관리자 화면에서 SSE로 수신한 신규 주문 알림](docs/images/admin-live-notification.jpg)

관리자 로그인 상태에서 새 주문을 받으면 새로고침 없이 알림을 표시합니다. 주문 확인 버튼으로 해당 주문 상세를 열 수 있습니다.

## 핵심 비즈니스 규칙·설계

| 항목 | 규칙 |
|---|---|
| 고객 구분 | 회원가입 없이 이메일로 구분 |
| 배송 그룹 | 14:00 **이전** 주문은 당일, **14:00부터**는 다음 날을 배송 예정일로 저장 |
| 주문 병합 | 같은 이메일·배송 예정일·주소의 `ORDERED` 주문에 병합. 주소는 앞뒤 공백만 제거하며 우편번호는 비교하지 않음 |
| 취소·수정 | 고객 취소·일부 상품 취소는 제공하지 않음. 관리자의 수정·전체 취소는 `ORDERED` 상태에서만 가능 |
| 삭제 | 상품은 논리 삭제, 관리자 주문 삭제는 주문 상세까지 실제 삭제 |
| 주문 금액 | 주문 상세에 상품명·단가를 보관. 동일 상품 병합 시 기존 주문의 단가 유지 |
| 시간대 | `Asia/Seoul` |

배송 스케줄러는 매일 14:30에 배송 예정일이 어제 이하인 `SHIPPING` 주문을 먼저 `DELIVERED`로 바꾸고, 오늘 이하인 `ORDERED` 주문을 `SHIPPING`으로 바꿉니다. 서버 중단으로 놓친 날짜도 다음 실행에 처리합니다.

현재 통계는 결제 승인 내역이 아닌 주문 데이터 기반 집계입니다. 주문 수정·병합·실제 삭제 시 집계 결과도 바뀔 수 있습니다. 자세한 기준은 [설계 문서](docs/architecture.md)를 참고하세요.

## 기술 스택·적용 방식

| 영역 | 기술 |
|---|---|
| Backend | Java 21, Spring Boot 4.2.0, Spring Data JPA, Spring Security, Lombok |
| Database | H2 — local: 파일 DB / test: 인메모리 DB |
| Frontend | React 19, Vite 8, React Router 8, oxlint |
| Test | JUnit Jupiter, Mockito, Spring Boot Test, Node.js 내장 테스트 러너 |
| Notification | SSE, Spring 트랜잭션 이벤트, 전용 메모리 작업 큐, Discord Webhook |
| Deployment | Railway(API·H2), Vercel(프론트), 커스텀 도메인·HTTPS |

세부 버전은 [backend/build.gradle](backend/build.gradle), [frontend/package.json](frontend/package.json), [frontend/package-lock.json](frontend/package-lock.json)을 기준으로 확인합니다. MySQL·Docker·Redis는 사용하지 않습니다.

| 기술 | 프로젝트에서의 적용 |
|---|---|
| Spring Data JPA | 엔티티 관계·트랜잭션, 파라미터 바인딩 쿼리, 주문 조회·통계 집계 |
| React | 고객·관리자 라우트, 공통 레이아웃·컴포넌트, 인증 상태 관리 |
| SSE | 주문 접수 소식을 서버에서 브라우저로 전달 |
| Spring 이벤트·전용 실행기 | 주문 커밋 이후 SSE·Discord를 서로 다른 큐에서 비동기 처리 |

## 시스템 구성·ERD

```mermaid
flowchart LR
    U[고객·관리자] --> FE[React · Vercel]
    FE -->|REST API| BE[Spring Boot · Railway]
    BE -->|Spring Data JPA| DB[(H2)]
    BE -->|SSE 주문 알림| FE
    BE -->|비동기 주문 알림| D[Discord]
```

고객과 관리자는 하나의 React 앱에서 서로 다른 화면을 사용합니다. Spring Boot가 인증·상품·주문·통계를 처리하고, 주문 저장 완료 후 SSE·Discord 알림을 비동기로 전달합니다. Discord 알림은 웹후크가 설정된 경우에 전송합니다.

### ERD
![상품·주문·주문 상세의 관계를 나타낸 ERD](docs/images/erd.png)

관계와 삭제·스냅샷 정책은 [ERD·설계 문서](docs/architecture.md)에서 설명합니다.

## 프로젝트 구조

백엔드는 도메인 안에서 역할별로 나누고, 테스트도 같은 역할 기준으로 배치합니다.

```text
backend/src/main/java/com/cafe/beanorder/
├── product/        상품 관리
│   ├── controller/ · service/ · repository/ · entity/
│   ├── dto/request/ · dto/response/
│   └── initializer/
├── order/          주문·배송
│   ├── controller/ · service/ · repository/ · entity/
│   ├── dto/request/ · dto/response/
│   └── scheduler/
├── admin/          관리자 인증
│   ├── controller/ · service/ · config/ · token/
│   └── dto/request/ · dto/response/
├── stats/          통계
│   ├── controller/ · service/ · repository/
│   ├── repository/projection/
│   └── dto/response/
├── notification/   공통 이벤트·설정, sse/ · discord/
└── global/         config/ · error/ · security/

frontend/src/
├── pages/ · layouts/           화면·공통 틀
├── components/                공통·상품·주문·통계·알림 UI
├── api/ · auth/               API 요청·관리자 인증
├── notifications/             SSE 연결·파싱·재접속
└── styles/                    공통·화면별 스타일
```

클래스별 위치, 통계 조회 결과와 응답 DTO의 구분, 패키지 이동 시 주의점은 [패키지 구조 가이드](docs/package-structure.md)를 참고하세요.

## 시작하기

Java 21과 Node.js 22.22 이상이 필요합니다. 아래 명령은 **Windows PowerShell** 기준입니다.

### 1. 저장소 받기

```powershell
git clone --branch dev https://github.com/prgrms-be-devcourse/NBE14-16-1-team2.git
cd NBE14-16-1-team2
```

### 2. 백엔드 실행

```powershell
cd backend
# 최초 1회: 파일을 복사한 뒤 LOCAL_DB_PASSWORD 값을 설정합니다.
Copy-Item config\local-db.properties.example config\local-db.properties
# 최초 1회: 파일을 복사한 뒤 ADMIN_PASSWORD(관리자 비밀번호) 값을 정합니다.
Copy-Item config\local-admin.properties.example config\local-admin.properties
.\gradlew.bat bootRun
```

- 기본 API 주소: `http://localhost:8080`
- 로컬 관리자 비밀번호: `config/local-admin.properties`의 `ADMIN_PASSWORD` 값 (Git 제외, 각자 PC에서 지정). 이 파일과 환경변수가 모두 없으면 서버가 시작되지 않습니다.
- H2 파일: `backend/data/bean-order.mv.db`. 처음 실행할 때 상품이 없으면 기본 상품 4개를 등록합니다.
- `local-db.properties`가 이미 있다면 다시 복사하지 않습니다. 기존 H2 파일의 비밀번호와 설정값을 일치시켜야 합니다.

### 3. 프론트엔드 실행

새 터미널을 열고 저장소의 `frontend` 폴더에서 실행합니다.

```powershell
cd frontend
npm.cmd ci
# 최초 1회만 복사합니다. 기본 API 주소는 http://localhost:8080입니다.
Copy-Item .env.example .env.local
npm.cmd run dev
```

| 주소 | 화면 |
|---|---|
| `http://localhost:5173/customer` | 고객 상품·주문 |
| `http://localhost:5173/admin/login` | 관리자 로그인 |
| `http://localhost:5173/admin/products` | 상품 관리 |
| `http://localhost:5173/admin/orders` | 주문 검색·관리 |
| `http://localhost:5173/admin/stats` | 통계 대시보드 |

`VITE_API_BASE_URL` 변경 후에는 프론트를 재시작합니다. 포트 충돌, macOS·Linux 명령, 인증·CORS 설정은 [개발 가이드](docs/development.md)를 참고하세요.

### 4. 검증

백엔드와 프론트 폴더에서 각각 실행합니다.

```powershell
# backend/
.\gradlew.bat build
```

```powershell
# frontend/
npm.cmd run test
npm.cmd run lint
npm.cmd run build
```

백엔드는 테스트 전용 인메모리 DB를 사용합니다. 프론트 `test`는 알림 스트림·파서·이동 판단 등의 테스트입니다. 세부 검증 기록은 PR에 남깁니다.

## 협업

| 브랜치 | 용도 |
|---|---|
| `dev` | 개발 통합 브랜치, 기능 PR의 대상 |
| `feature/{작업명}` | 기능별 작업 브랜치 |
| `main` | 배포·제출 기준 브랜치 |

`dev`에서 작업 브랜치를 만들고, 작업 후 `dev` 대상으로 PR을 올립니다. 최신 `dev` 반영·충돌 해결·검증 후 팀 리뷰를 거쳐 머지합니다. 운영 배포에 실제로 연결된 브랜치는 Railway·Vercel 설정에서 별도로 확인합니다.

커밋·이름 규칙은 [개발·협업 가이드](docs/development.md#협업-규칙), PR 작성은 [PR 템플릿](.github/pull_request_template.md)을 따릅니다.

## 문서

| 문서 | 내용 |
|---|---|
| [API 안내](docs/api.md) | 엔드포인트 표, 요청·응답, 주문 검색·페이지네이션, 인증·오류 |
| [ERD·설계](docs/architecture.md) | 시스템 구조, 엔티티 관계, 스냅샷·삭제 규칙, 배송·통계 기준 |
| [패키지 구조](docs/package-structure.md) | 상품·주문·인증·통계의 역할별 클래스 위치, 테스트 배치 기준 |
| [개발·협업 가이드](docs/development.md) | 환경변수, 실행·검증, 배포, 브랜치·커밋·이름 규칙, 후속 논의 |
| [실시간 주문 알림](docs/order-notifications.md) | SSE·Discord 설정, 비동기 처리, 재접속, 메모리 큐의 한계 |
