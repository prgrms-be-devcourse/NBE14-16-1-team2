# 실시간 주문 알림 (관리자 SSE + Discord Webhook)

고객 주문이 접수되면 **관리자 로그인 상태인 모든 화면**(관리자 화면·고객 화면)에 새로고침 없이 팝업을 띄우고, 같은 내용을 Discord 채널로 보냅니다.
관리자 로그인을 하지 않은 일반 고객에게는 연결도 팝업도 없습니다.
알림은 **주문 저장·응답과 분리**되어 있어, 알림이 실패하거나 느려도 주문은 그대로 성공합니다.

> 사용 기술: SSE(Server-Sent Events) + Spring 내부 이벤트(`@TransactionalEventListener`) + 용량이 정해진 메모리 작업 큐(`ThreadPoolTaskExecutor`).
> RabbitMQ·Kafka·Redis 같은 외부 메시지 브로커는 사용하지 않습니다. 메모리 큐의 한계는 [8. 한계](#8-메모리-큐내부-이벤트의-한계)를 꼭 읽어 주세요.

## 1. 전체 흐름

```mermaid
sequenceDiagram
    participant C as 고객 화면
    participant API as POST /api/orders<br/>(OrderService, 트랜잭션)
    participant L as OrderNotificationListener<br/>(AFTER_COMMIT)
    participant QS as SSE 작업 큐<br/>(스레드 2, 큐 100)
    participant QD as Discord 작업 큐<br/>(스레드 1, 큐 100)
    participant A as 관리자 로그인 상태인 화면<br/>(AdminOrderNotificationHost)
    participant D as Discord

    C->>API: 주문 생성 (새 주문 또는 기존 주문에 병합)
    API->>API: 저장·flush, 응답 DTO 생성
    API->>API: OrderAcceptedEvent 발행 (요청당 1개)
    API-->>C: 201 Created (알림과 무관하게 응답)
    Note over API,L: 트랜잭션 커밋 성공 후에만 리스너 실행<br/>롤백되면 알림 없음
    L->>QS: SSE 전송 작업 넣기 (가득 차면 건너뜀 + 로그)
    L->>QD: Discord 전송 작업 넣기 (웹훅 설정 시, 가득 차면 건너뜀)
    QS-->>A: event: order-accepted (연결된 모든 관리자)
    QD-->>D: Webhook POST (타임아웃·제한된 재시도)
```

| 단계 | 처리 | 실패·지연 시 |
|---|---|---|
| 주문 저장 | 기존 `OrderService.create_order` 그대로 (금액·스냅샷·병합 방식 변경 없음) | 기존 오류 응답 (400·404 등), 이벤트 없음 |
| 이벤트 발행 | 응답 DTO를 만든 뒤 `OrderAcceptedEvent` 1개 발행 | — |
| 커밋 후 리스너 | `@TransactionalEventListener(AFTER_COMMIT)`. 요청 스레드에서 **큐에 넣기만** 함 | 모든 예외를 잡아 로그만 남김 → 주문 응답 영향 없음 |
| SSE 전송 | SSE 전용 실행기 스레드가 연결별로 전송 | 실패한 연결만 정리, 다른 관리자 연결은 계속 |
| Discord 전송 | Discord 전용 실행기(스레드 1개)가 전송·재시도 | 재시도 후에도 실패하면 로그만 남김 |

### 알림 대상

| 대상 | 알림 |
|---|---|
| 고객 새 주문 | ✅ "새 주문이 접수되었습니다" |
| 고객 주문이 기존 주문에 병합됨 | ✅ "추가 주문이 접수되었습니다" (기존 주문 번호) |
| 주문 실패(없는 상품·검증 오류)·롤백 | ❌ |
| 관리자 수정·취소·삭제, 스케줄러 상태 변경 | ❌ (이번 범위 아님) |

### 표시 범위

| 사용자 상태 | 화면 | SSE 연결 | 팝업 |
|---|---|---|---|
| 관리자 로그인 (토큰 있음) | 관리자 화면 (`/admin/*`) | ✅ 탭당 1개 | ✅ |
| 관리자 로그인 (토큰 있음) | 고객 화면 (`/customer` 등) | ✅ 같은 연결 유지 | ✅ (같은 디자인) |
| 관리자 로그인 안 함 (일반 고객) | 모든 화면 | ❌ 요청하지 않음 | ❌ |
| 로그아웃·토큰 만료(401·`auth-expired`) | 모든 화면 | 연결·재접속 타이머 정리 | 남은 팝업 제거 |

- 토큰이 있다는 것은 "로그인한 적 있음"일 뿐입니다. 실제로 유효한지는 서버의 기존 Bearer 토큰 검증이 판단하고, 무효·만료면 401 → 기존 관리자 인증 만료 처리(토큰 삭제)로 연결됩니다.
- 여러 탭 사이의 연결 공유는 하지 않습니다. 관리자 화면을 연 탭마다 연결이 하나씩 생깁니다.

### "주문 확인" 버튼

알림을 받았다는 이유만으로 화면을 옮기거나 목록·폼을 초기화하지 않습니다. 버튼을 눌렀을 때만 아래처럼 동작합니다.

| 상황 | 동작 |
|---|---|
| 관리자 화면, 열린 창 없음 | 관리자 주문 화면(`/admin/orders`)으로 이동해 목록을 다시 불러오고 해당 주문 상세를 엶 |
| 고객 화면 | 팝업 안에서 "장바구니·작성 중인 주문 내용이 사라질 수 있습니다. 이동할까요?" 확인 → "이동"을 눌러야 이동, "머무르기"면 그대로 |
| 어느 화면이든 모달(수정 폼·확인 창 등)이 열려 있음 | 이동하지 않고 "열려 있는 창을 먼저 닫거나 저장한 뒤 다시 눌러 주세요" 안내 |
| 주문 화면에 도착했는데 다른 창이 열려 있음 | 상세를 덮어쓰지 않고 안내 문구만 |

## 2. 파일별 역할

### 백엔드 (`backend/src/main/java/com/cafe/beanorder/`)

| 파일 | 역할 |
|---|---|
| `order/service/OrderService.java` (수정) | 저장·응답 생성 후 `OrderAcceptedEvent` 발행. 병합 전 누적값을 읽어 이번 추가분을 계산 |
| `notification/OrderAcceptedEvent.java` | 불변 이벤트 (주문 번호·이벤트 ID·접수 시각·병합 여부·배송일·추가분/누적 수량·금액). 개인정보 없음 |
| `notification/OrderNotificationListener.java` | 커밋 후 SSE·Discord 작업을 각자의 큐에 넣음. 큐 포화·예외를 잡아 로그만 남김 |
| `notification/NotificationConfig.java` | SSE·Discord 전용 실행기(용량 제한 큐, AbortPolicy), Discord 클라이언트 빈 |
| `notification/NotificationProperties.java` | `app.notification.*` 설정. 0 이하 값 거부, 웹훅 주소 `toString` 가림 |
| `notification/sse/AdminNotificationController.java` | `GET /api/admin/notifications/stream`. 프록시 버퍼링 방지 헤더 |
| `notification/sse/AdminNotificationSseService.java` | 연결 관리(상한·정리), ready·heartbeat·order-accepted·auth-expired 전송, 토큰 만료 연결 종료. `SmartLifecycle`로 서버 종료 시 웹 서버 graceful shutdown보다 먼저 연결을 닫음 |
| `notification/discord/DiscordWebhookUrl.java` | `DISCORD_WEBHOOK_URL` 형식 검증 (오류 메시지에 주소 미포함) |
| `notification/discord/DiscordWebhookClient.java` | Java 기본 `HttpClient`로 전송. 타임아웃·재시도·429 처리, `allowed_mentions` 차단 |
| `global/security/SecurityConfig.java` (수정) | `ASYNC` dispatch 허용 추가 (SSE 종료 시 비동기 dispatch가 401로 막히지 않도록) |
| `global/security/AdminTokenAuthenticationFilter.java` (수정) | 토큰 추출 메서드를 SSE 컨트롤러에서 재사용하도록 `public` |
| `global/error/ErrorCode.java` (수정) | `NOTIFICATION_CONNECTION_LIMIT`(503), `NOTIFICATION_UNAVAILABLE`(503, 서버 종료 중) 추가 |
| `resources/application.properties` (수정) | 알림 설정 기본값 |

### 프론트엔드 (`frontend/src/`)

| 파일 | 역할 |
|---|---|
| `notifications/AdminOrderNotificationHost.jsx` | **화면 공통 알림 호스트.** `App`의 `Routes` 옆(인증 Provider·라우터 안)에 한 번 배치. 관리자 로그인 상태일 때만 구독·팝업 표시, "주문 확인" 처리 |
| `notifications/orderCheckAction.js` | "주문 확인" 판단 (이동 / 고객 화면 확인 / 모달 열림 안내) |
| `notifications/sseParser.js` | fetch 스트림 텍스트 → SSE 이벤트. 청크 분할·한 청크 여러 이벤트·CRLF/CR·주석 처리 |
| `notifications/adminNotificationStream.js` | fetch 스트리밍 연결, 401·auth-expired 처리, heartbeat 감시, 지수 백오프 재접속, `stop()` |
| `notifications/reconnectDelay.js` | 재접속 대기 시간 (0.5~1초부터 2배씩, 최대 15~30초) |
| `notifications/recentIdSet.js` | 최근 이벤트 ID 200개만 기억 (중복 표시 방지) |
| `notifications/useAdminOrderNotifications.js` | 로그인 중에만 구독, 로그아웃 시 남은 알림 정리, 알림 목록(최대 30개 보관·3개 표시), 재접속 안내 |
| `components/notification/OrderNotificationToasts.jsx` | 페이지 내부 팝업 (`role="status"`, 닫기, 주문 확인, 이동 전 확인) — 고객·관리자 화면 같은 디자인 |
| `styles/notification.css` | 팝업 스타일 (기존 디자인 토큰·SUIT 폰트) |
| `App.jsx` (수정) | `AdminOrderNotificationHost` 배치 |
| `layouts/AdminLayout.jsx` (수정) | 알림 코드 없음 (이전 버전의 구독·팝업을 Host로 옮김) |
| `pages/admin/AdminOrdersPage.jsx` (수정) | 알림의 주문 번호로 상세 API를 직접 조회해 현재 검색 조건·페이지와 무관하게 엶. 목록은 별도로 갱신. 열린 창이 있거나 조회 중 화면을 벗어나면 덮어쓰지 않음. 삭제·병합으로 없어진 주문은 별도 안내 |
| `api/adminApi.js` (수정) | `report_admin_unauthorized` 추가 (스트림의 401을 기존 관리자 401 처리로 연결) |
| `index.css` (수정) | `notification.css` 불러오기 |
| `notifications/*.test.js`, `package.json`의 `test` 스크립트 | Node 내장 테스트 러너(`node --test`)로 실행. 추가 설치 없음 |

## 3. SSE API와 이벤트 형식

`GET /api/admin/notifications/stream`

| 항목 | 내용 |
|---|---|
| 인증 | 기존 관리자 토큰. `Authorization: Bearer {token}` **헤더로만**. URL 쿼리 토큰은 받지 않음 |
| 요청 헤더 (권장) | `Accept: text/event-stream, application/json` (오류 응답 JSON도 받을 수 있게) |
| 응답 헤더 | `Content-Type: text/event-stream`, `Cache-Control: no-cache, no-transform`, `X-Accel-Buffering: no` (프록시 버퍼링 방지) |
| 401 | 헤더 없음·잘못된 토큰·만료 → `{"code":"UNAUTHORIZED",...}` (기존 관리자 인증과 동일) |
| 503 | 동시 연결 수 상한 초과 → `{"code":"NOTIFICATION_CONNECTION_LIMIT",...}` / 서버 종료 중 → `{"code":"NOTIFICATION_UNAVAILABLE",...}` (프론트는 백오프로 재접속) |
| 연결 유지 | 최대 30분(`timeout`) 후 서버가 정상 종료 → 프론트가 재접속 |
| 서버 종료·재시작 | 웹 서버 graceful shutdown보다 **먼저** 열린 SSE 연결을 모두 닫고 새 연결을 503으로 거절 → 종료가 SSE 연결 때문에 기다리지 않음 (수정 전에는 연결이 열려 있으면 기본 대기 시간 30초를 꽉 채운 뒤 종료됨) |

브라우저 `EventSource`는 `Authorization` 헤더를 보낼 수 없어서, 프론트는 `fetch` 스트리밍으로 받아 직접 해석합니다.

### 이벤트

| `event` | 시점 | `data` 예시 |
|---|---|---|
| `ready` | 연결 직후 | `{"heartbeatIntervalSeconds":15}` |
| `heartbeat` | 15초마다 | `{}` |
| `order-accepted` | 주문 접수 커밋 후 (`id` = 이벤트 ID) | 아래 |
| `auth-expired` | heartbeat·전송 시 토큰이 만료됨 → 이 이벤트 후 서버가 연결 종료 | `{"code":"UNAUTHORIZED"}` |

```
id: 3f0c6a2e-...
event: order-accepted
data: {"eventId":"3f0c6a2e-...","orderId":12,"acceptedAt":"2026-11-30T14:03:12","merged":true,
       "deliveryDate":"2026-12-01","addedQuantity":2,"addedAmount":12000,"orderTotalQuantity":5,"orderTotalAmount":31000}
```
(실제 data는 한 줄)

| 필드 | 의미 |
|---|---|
| `eventId` | 이벤트 식별자 (UUID). 프론트 중복 표시 방지·로그 추적용 |
| `orderId` | 주문 번호 (병합이면 기존 주문 번호) |
| `acceptedAt` | **이번 요청**의 접수 시각 (병합돼도 기존 주문 시각이 아님) |
| `merged` | 기존 주문에 병합됐는지 |
| `addedQuantity` / `addedAmount` | **이번 요청으로 늘어난** 수량·금액 (병합 시 같은 상품은 기존 주문 당시 단가 기준) |
| `orderTotalQuantity` / `orderTotalAmount` | 병합 후(또는 새 주문의) **주문 전체 누적** 수량·금액 |

고객 이메일·주소·우편번호는 이벤트·팝업·Discord 어디에도 포함하지 않습니다.

## 4. Discord Webhook 설정

### 웹훅 만들기
1. Discord에서 알림을 받을 채널의 **채널 편집(톱니바퀴) → 연동 → 웹후크 → 새 웹후크**
2. 이름을 정하고 **웹후크 URL 복사**
3. 복사한 주소는 비밀번호처럼 다룹니다. 주소만 있으면 누구나 그 채널에 글을 쓸 수 있습니다.
   **코드·Git·README·채팅·프론트 `VITE_` 환경변수에 붙여 넣지 마세요.** 노출됐다면 Discord에서 웹후크를 삭제하고 새로 만드세요.

### 환경변수

| 이름 | 필수 | 설명 |
|---|---|---|
| `DISCORD_WEBHOOK_URL` | 선택 | 없거나 비어 있으면 **Discord만 꺼지고** 주문·관리자 SSE는 정상 동작 |

허용 형식: `https://discord.com/api/webhooks/{숫자 ID}/{토큰}` (`discordapp.com`, `ptb.discord.com`, `canary.discord.com`, `/api/v10/webhooks/...`도 허용).
`http://`, 다른 도메인, 포트·사용자 정보·쿼리(`?wait=true` 등)가 있으면 **서버 시작을 중단**합니다. 오류 메시지에는 주소를 출력하지 않습니다.

로컬 (PowerShell, 그 창에서만 유효)
```powershell
$env:DISCORD_WEBHOOK_URL = "<복사한 웹후크 주소>"
.\gradlew.bat bootRun
```

Railway: 프로젝트 → 백엔드 서비스 → **Variables** → `New Variable` → 이름 `DISCORD_WEBHOOK_URL`, 값에 웹후크 주소 → 저장 후 재배포.

### 보내는 메시지
```
➕ 추가 주문이 접수되었습니다 (주문 #12에 병합)
접수 시각: 2026-11-30 14:03:12
배송 예정일: 2026-12-01
이번 접수: 2개, 12,000원
병합 후 누적: 5개, 31,000원
```
- `allowed_mentions: {"parse": []}` 로 `@everyone`·역할·사용자 멘션이 울리지 않습니다.
- 리다이렉트를 따라가지 않고, 응답 본문은 읽지 않고 버립니다.

## 5. 큐 용량·타임아웃·재시도 정책

| 설정 키 | 기본값 | 설명 |
|---|---|---|
| `app.notification.sse.max-connections` | 20 | 관리자 SSE 동시 연결 상한 (초과 시 503) |
| `app.notification.sse.timeout` | `PT30M` | 연결 최대 유지 시간 |
| `app.notification.sse.heartbeat-interval` | `PT15S` | heartbeat·토큰 만료 확인 주기 |
| `app.notification.executor.sse-queue-capacity` | 100 | SSE 작업 큐 (스레드 2) |
| `app.notification.executor.discord-queue-capacity` | 100 | Discord 작업 큐 (스레드 1, 순서대로 전송) |
| `app.notification.discord.connect-timeout` | `PT3S` | 연결 타임아웃 |
| `app.notification.discord.request-timeout` | `PT5S` | 요청 1회 응답 타임아웃 |
| `app.notification.discord.max-attempts` | 3 | 최대 시도 횟수 (첫 시도 포함) |
| `app.notification.discord.retry-backoff` | `PT1S` | 5xx·타임아웃·네트워크 오류 재시도 대기 (1초 → 2초) |
| `app.notification.discord.max-retry-after` | `PT10S` | 429 `Retry-After`가 이보다 길면 재시도하지 않음 |

| 상황 | 처리 |
|---|---|
| 작업 큐 가득 참 | 그 알림만 건너뛰고 `주문 알림 큐 포화로 건너뜀 channel=… eventId=… orderId=…` 경고 로그. 주문 응답은 정상 |
| 요청 스레드에서 대신 실행 | 하지 않음 (`CallerRunsPolicy` 미사용) |
| Discord 2xx | 성공 |
| Discord 429 | `Retry-After`(없으면 `X-RateLimit-Reset-After`, 없으면 1초)만큼 기다렸다 재시도. 최대 10초 |
| Discord 5xx·타임아웃·네트워크 오류 | 1초, 2초 대기 후 재시도 (최대 3회) |
| Discord 그 밖의 4xx (잘못된 웹훅 등) | 재시도하지 않음 |
| 최종 실패 로그 | `Discord 알림 실패 eventId=… orderId=… result=SERVER_ERROR status=500` (웹훅 주소·토큰·응답 본문·예외 메시지 없음) |
| Discord가 느릴 때 | Discord 전용 스레드만 기다리므로 SSE 전송은 막히지 않음 |

### 프론트 재접속

| 상황 | 처리 |
|---|---|
| 연결 끊김·5xx·503·네트워크 오류 | 0.5~1초부터 2배씩 늘려 최대 15~30초 간격으로 재접속 (무작위로 흔들어 동시 재접속 방지) |
| heartbeat가 45초(주기 × 3) 동안 없음 | 연결이 멈춘 것으로 보고 끊은 뒤 재접속 |
| 401 응답·`auth-expired` 이벤트 | **재접속하지 않음**. 기존 관리자 401 처리(토큰 삭제). 관리자 화면이면 로그인 화면으로 이동, 고객 화면이면 그 자리에서 알림만 멈추고 남은 팝업 제거 |
| 로그아웃 | 연결 중단, 재접속 타이머 정리, 남은 팝업 제거, 다시 연결하지 않음 |
| 고객 ↔ 관리자 화면 이동, 상품 ↔ 주문 화면 이동 | `AdminOrderNotificationHost`가 `Routes` 밖에 있어 다시 마운트되지 않음 → 연결 하나 유지 |
| React StrictMode (개발) | effect 정리에서 첫 연결을 중단 → 실제 연결은 하나 |
| 다시 연결됨 | "끊긴 동안의 주문은 주문 목록에서 확인하세요" 안내 표시 |

## 6. 로컬 검증 방법

1. 백엔드 실행 (`backend` 폴더, 관리자 비밀번호는 `config/local-admin.properties`)
   ```powershell
   .\gradlew.bat bootRun
   ```
2. 프론트 실행 (`frontend` 폴더, `.env.local`의 `VITE_API_BASE_URL=http://localhost:8080`)
   ```powershell
   npm.cmd run dev
   ```
3. http://localhost:5173/admin/login 에서 로컬 관리자 비밀번호로 로그인 → 상품 관리 화면에 머무름
4. 다른 창에서 http://localhost:5173/customer 로 주문 → 관리자 화면 오른쪽 아래에 "새 주문이 접수되었습니다" 팝업
5. 같은 이메일·주소로 한 번 더 주문 → "추가 주문이 접수되었습니다" + "기존 주문에 병합"
6. "주문 확인" → 주문 관리 화면으로 이동해 해당 주문 상세가 열림
7. 관리자로 로그인한 탭에서 헤더의 "고객 화면 보기"로 고객 화면에 가 있어도, 다른 창의 주문 알림 팝업이 뜸.
   이 상태에서 "주문 확인"을 누르면 이동 전 확인이 나오고, "이동"을 눌러야 관리자 주문 화면으로 감
8. 로그아웃하거나 시크릿 창(관리자 토큰 없음)으로 고객 화면을 열면 스트림 요청과 팝업이 없음
9. (선택) Discord: `DISCORD_WEBHOOK_URL`을 설정하고 1~4 반복 → 채널에 메시지. **실제 채널로 보내기 전에 팀과 확인하세요.**

명령줄로 스트림만 보기 (PowerShell, 토큰은 화면에 출력하지 않음)
```powershell
$token = (Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/admin/login -ContentType 'application/json' -Body '{"password":"admin"}').token
curl.exe -N -H "Authorization: Bearer $token" -H "Accept: text/event-stream" http://localhost:8080/api/admin/notifications/stream
```

자동 테스트
```powershell
cd backend; .\gradlew.bat build
```
```powershell
cd frontend; npm.cmd run test; npm.cmd run lint; npm.cmd run build
```

## 7. 보안·개인정보

- SSE 경로는 `/api/admin/**`라 기존 Bearer 토큰 검사를 그대로 받습니다. 별도 토큰·JWT·쿠키를 추가하지 않았습니다.
- 연결 중 토큰이 만료되면 다음 heartbeat(최대 15초 후)에 `auth-expired`를 보내고 연결을 닫습니다.
- 서버 로그에 토큰·`Authorization` 헤더·웹훅 주소·고객 이메일·주소·외부 오류 본문을 남기지 않습니다. (테스트로 확인)
- Spring Security는 `ASYNC` dispatch를 다시 인가하지 않습니다. SSE 종료 시 생기는 비동기 dispatch는 이미 토큰 검사를 통과한 요청의 후속 처리이기 때문이며, 이 설정이 없으면 연결 종료 때 `AuthorizationDeniedException`이 납니다. (테스트로 확인)

## 8. 메모리 큐·내부 이벤트의 한계

이 구현은 **영속적인 분산 메시지 브로커(RabbitMQ·Kafka 등)와 다릅니다.** 알림은 "최선을 다해 보내는" 보조 기능입니다.

| 한계 | 내용 |
|---|---|
| 재시작 시 소멸 | 큐에 남은 SSE·Discord 작업은 서버 종료·재시작 시 **사라집니다.** (다시 보내지 않음) |
| 다중 서버 미공유 | 서버가 여러 대면 주문을 받은 서버에 연결된 관리자에게만 SSE가 갑니다. 관리자 토큰도 서버별 메모리라 공유되지 않습니다. |
| 재접속 시 누락 | 연결이 끊긴 동안의 주문 알림은 재접속해도 **자동으로 다시 오지 않습니다.** (서버가 이벤트를 보관하지 않음, `Last-Event-ID` 재생 없음) |
| 큐 포화 | 짧은 시간에 주문이 몰려 큐(각 100)가 가득 차면 그 알림은 건너뜁니다. |
| Discord 장애 | 재시도 후에도 실패하면 그 메시지는 보내지 않습니다. |
| 커밋 직후 서버 중단 | 주문은 저장됐지만 알림 작업이 실행되기 전에 서버가 멈추면 알림이 없습니다. |

**따라서 주문의 최종 확인 수단은 관리자 "주문 관리" 목록(`GET /api/admin/orders`)입니다.** 팝업·Discord는 "새 주문이 있다"는 신호일 뿐이며, 팝업의 "주문 확인"도 목록을 서버에서 다시 불러와 보여 줍니다.

## 9. 미확정·후속 후보

| 항목 | 현재 |
|---|---|
| heartbeat 주기·연결 수·큐 용량 | 임시값 (15초·20개·각 100) |
| 관리자 수정·취소·삭제 알림 | 이번 범위 아님 |
| 놓친 알림 재생 (`Last-Event-ID`) | 미구현 |
| 다중 서버 운영 | 공유 저장소·브로커 필요 (현재 단일 서버 전제) |
| 브라우저 시스템 알림·소리 | 미구현 (페이지 내부 팝업만) |
