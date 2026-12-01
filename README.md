# ☕ Null 위한 Coffee

회원가입 없이 이메일로 원두를 주문하고, 관리자가 상품·주문·배송 현황을 관리하는 서비스입니다.

**NBE14-16-1-team2** · Spring Boot + React

[서비스 바로가기](https://nullcoffee.cucl.store) · [API 안내](docs/api.md) · [ERD·설계](docs/architecture.md) · [개발·협업 가이드](docs/development.md) · [실시간 알림](docs/order-notifications.md)

## 서비스 미리보기

### 원두 상품·장바구니

![원두 상품 카드와 상품을 담은 장바구니 화면](docs/images/customer-products.jpg)

원두를 골라 장바구니에 담고, 이메일과 배송지를 입력해 주문합니다.

<details>
<summary>관리자 로그인·ERD 보기</summary>

### 관리자 로그인

![관리자 비밀번호 로그인 화면](docs/images/admin-login.jpg)

로그인 후 상품·주문·통계 관리 화면을 이용할 수 있습니다.

### ERD

![상품·주문·주문 상세의 관계를 나타낸 ERD](docs/images/erd.png)

관계와 삭제·스냅샷 정책은 [ERD·설계 문서](docs/architecture.md)에서 설명합니다.

</details>

## 주요 기능

최신 `dev`에 반영된 기능입니다.

| 구분 | 기능 |
|---|---|
| 고객 | 원두 목록·상세 조회, 장바구니, 이메일·배송지 입력 후 주문, 주문 결과 확인 |
| 관리자 인증 | 비밀번호 로그인, Bearer 토큰 검사, 화면 보호, 브라우저 토큰 삭제 방식의 로그아웃 |
| 상품 관리 | 상품 등록·수정·논리 삭제, 삭제 상품을 포함한 관리자 조회 |
| 주문 관리 | 주문 상세·수정·취소·삭제, 상태·이메일·주소·배송일 기간 검색, 서버 페이지네이션 |
| 배송 | 오후 2시 기준 배송 그룹 계산, 동일 배송 그룹 주문 병합, 매일 14:30 상태 전환 |
| 통계 | 기간별 요약, 일별·월별 매출, 많이 팔린 원두 Top 3, 주문 상태 현황 |
| 알림 | 관리자 로그인 상태의 고객·관리자 화면에서 SSE 팝업, 선택적 Discord 웹후크 전송 |

## 핵심 규칙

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

## 기술 스택

| 영역 | 기술 |
|---|---|
| Backend | Java 21, Spring Boot 4.2.0, Spring Data JPA, Spring Security, Lombok |
| Database | H2 — local: 파일 DB / test: 인메모리 DB |
| Frontend | React 19, Vite 8, React Router 8, oxlint |
| Test | JUnit Jupiter, Mockito, Spring Boot Test, Node.js 내장 테스트 러너 |
| Notification | SSE, Spring 트랜잭션 이벤트, 전용 메모리 작업 큐, Discord Webhook |
| Deployment | Railway(API·H2), Vercel(프론트), 커스텀 도메인·HTTPS |

세부 버전은 [backend/build.gradle](backend/build.gradle), [frontend/package.json](frontend/package.json), [frontend/package-lock.json](frontend/package-lock.json)을 기준으로 확인합니다. MySQL·Docker·Redis는 사용하지 않습니다.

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
.\gradlew.bat bootRun
```

- 기본 API 주소: `http://localhost:8080`
- 로컬 관리자 비밀번호: `admin` (`ADMIN_PASSWORD` 환경변수로 변경 가능)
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
| [정리 전 README 기록](docs/archive/README-before-cleanup.md) | 과거 WBS·검증 로그·명세 논의 원문. 현재 구현 상태 안내로 사용하지 않음 |

팀 구성·담당자·세부 일정은 팀 WBS에서 관리하며, 이 문서에는 확인되지 않은 이름이나 일정을 기입하지 않습니다.
