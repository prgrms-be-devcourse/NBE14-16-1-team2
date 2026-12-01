# 개발·협업 가이드

[README로 돌아가기](../README.md)

## 로컬 환경

| 항목 | 기준 |
|---|---|
| Java | 21. 없으면 Gradle toolchain의 다운로드 설정 사용 |
| Node.js | 22.22 이상 |
| API | `http://localhost:8080` |
| 프론트 | `http://localhost:5173` (`strictPort`) |
| DB | H2 파일: `backend/data/bean-order.mv.db` |
| 테스트 DB | H2 인메모리, `application-test.properties` |

기본 실행 순서는 [README 시작하기](../README.md#시작하기)를 참고하세요. 백엔드는 `backend/`, 프론트는 `frontend/`를 작업 디렉터리로 사용합니다.

### 환경변수

| 이름 | 위치 | 기본값·용도 |
|---|---|---|
| `LOCAL_DB_PASSWORD` | 백엔드 환경변수 또는 `backend/config/local-db.properties` | 로컬 H2 비밀번호. 기존 DB 생성 시의 값과 일치해야 함 |
| `ADMIN_PASSWORD` | 백엔드 환경변수 또는 `backend/config/local-admin.properties`(local 프로필) | 필수, 기본값 없음. 값은 Git·문서·메신저에 적지 않음 |
| `APP_ADMIN_TOKEN_TTL` | 백엔드 환경변수 | 기본 `1h`, 예: `30m`, `2h` |
| `APP_ADMIN_MAX_ACTIVE_TOKENS` | 백엔드 환경변수 | 기본 100개, 초과 시 가장 먼저 만료될 토큰부터 제거 |
| `CORS_ALLOWED_ORIGINS` | 백엔드 환경변수 | 기본 `http://localhost:5173,http://127.0.0.1:5173`, 쉼표 구분. 지정하면 기본 목록 전체를 교체 |
| `DISCORD_WEBHOOK_URL` | 백엔드 환경변수 | 선택. 없으면 Discord만 비활성, 주문·SSE는 동작 |
| `VITE_API_BASE_URL` | 프론트 `.env.local` 또는 배포 환경변수 | 필수 API 주소. 로컬 예: `http://localhost:8080` |

`VITE_` 값은 브라우저 빌드 결과에 포함됩니다. 비밀번호·토큰·Discord 웹후크를 넣지 않습니다. 로컬 설정 파일과 `.env.local`은 Git에서 제외됩니다.

H2 비밀번호를 바꿔도 기존 DB 파일의 비밀번호가 자동으로 변경되지는 않습니다. 이미지나 기본 상품을 바꾸려고 DB 파일을 지우면 주문 데이터도 함께 사라지므로, 필요한 데이터는 먼저 보존합니다.

### macOS·Linux

```bash
# backend/ — 최초 1회 복사 후 LOCAL_DB_PASSWORD·ADMIN_PASSWORD 설정
cp config/local-db.properties.example config/local-db.properties
cp config/local-admin.properties.example config/local-admin.properties   # ADMIN_PASSWORD 설정
chmod +x gradlew
./gradlew bootRun
```

```bash
# frontend/ — 최초 1회만 환경 파일 복사
npm ci
cp .env.example .env.local
npm run dev
```

### 포트 충돌

`Port 8080 was already in use`가 나오면 기존 서버를 확인해 종료하거나 다른 포트를 사용합니다.

```powershell
# backend/
.\gradlew.bat bootRun --args="--server.port=8081"
```

다른 API 포트를 쓰면 프론트의 `VITE_API_BASE_URL`도 함께 바꾼 뒤 개발 서버를 재시작합니다. 프론트 포트까지 바꾸면 백엔드 `CORS_ALLOWED_ORIGINS`도 맞춰야 합니다.

`bootRun`에서 `Started BeanOrderApplication`이 출력된 뒤 `EXECUTING` 상태가 유지되는 것은 서버 실행 중이라는 뜻입니다. 종료는 `Ctrl + C`를 사용합니다.

## 검증

| 위치 | 명령 | 확인 범위 |
|---|---|---|
| `backend/` | `.\gradlew.bat build` | 컴파일·패키징·백엔드 전체 테스트 |
| `frontend/` | `npm.cmd run test` | 알림 파서·연결·재접속·이동 판단 등 |
| `frontend/` | `npm.cmd run lint` | 정적 검사 |
| `frontend/` | `npm.cmd run build` | 운영 번들 생성 (`dist/`) |

macOS·Linux에서는 `./gradlew build`, `npm run ...`을 사용합니다. Windows에서 `npm.ps1` 실행 정책 오류가 나면 `npm.cmd`로 실행합니다.

- 배송 그룹은 정확히 14:00, 직전·직후, 월말·연말·윤년 등의 경계값을 검증합니다.
- 주문 병합은 Mockito Repository와 고정 `Clock`을 사용하는 단위 테스트, 순수 도메인 테스트, DB 통합 테스트로 나누어 확인합니다.
- 알림은 커밋·롤백, SSE 인증·만료·종료, Discord 모의 HTTP 응답·재시도 등을 검증합니다. 테스트 프로필에서는 실제 Discord 웹후크를 사용하지 않습니다.
- 테스트 실행 횟수·환경·수동 검증 결과는 해당 PR 본문에 기록합니다.

## 인증·CORS

관리자 토큰은 서버 메모리에서 관리하고 프론트는 탭별 `sessionStorage`에 보관합니다. 서버 재시작 시 다시 로그인해야 합니다. 토큰을 가진 것과 서버 인증을 통과한 것은 별개이며, 실제 관리자 API의 Bearer 검증을 기준으로 합니다.

Spring Security의 CORS 필터가 `/api/**`의 preflight를 먼저 처리합니다.

| 항목 | 설정 |
|---|---|
| 메서드 | `GET`, `POST`, `PUT`, `DELETE`, `OPTIONS` |
| 요청 헤더 | `Content-Type`, `Authorization` |
| credentials | 비활성화 (쿠키 인증 사용 안 함) |
| preflight 캐시 | 3600초 |

CORS는 브라우저의 응답 읽기 정책이며 관리자 권한 검사를 대신하지 않습니다. 현재 인증은 쿠키·서버 세션 대신 직접 넣는 Bearer 헤더를 사용합니다. 쿠키 인증으로 바꾸면 CSRF 설정을 다시 검토합니다.

## 배포

| 서비스 | 역할 | 주요 설정 |
|---|---|---|
| Railway | Spring Boot API·H2 | Root Directory `/backend`, JAR 빌드·실행, 관리자 비밀번호·CORS·선택적 Discord 웹후크 |
| Vercel | React 정적 파일 | Root Directory `frontend`, 빌드 `npm run build`, 출력 `dist`, `VITE_API_BASE_URL` |

- Railway의 연결 브랜치와 실제 배포 커밋을 확인합니다. 개발 통합본을 올릴 때는 `dev`를 사용하며, `main`을 연결하면 과거 코드가 다시 배포될 수 있습니다.
- CLI 수동 배포와 GitHub 연결 자동 배포는 별개입니다. Vercel도 Git 연결 여부를 확인하고, 연결하지 않았다면 프론트 디렉터리에서 `vercel.cmd --prod`로 배포합니다.
- 프론트 환경변수는 빌드에 반영되므로 변경 후 재배포가 필요합니다. 직접 URL 진입·새로고침을 위해 모든 앱 경로를 `index.html`로 보내는 SPA rewrite 설정을 배포에 유지합니다.
- 백엔드 CORS에 운영 프론트의 정확한 Origin을 등록합니다. 커스텀 도메인을 추가했으면 그 도메인도 포함합니다.
- 현재 코드에는 `local`·`test` 프로필만 있습니다. 운영 전용 프로필·DB 연결 설정을 별도로 준비하고, 운영 관리자 비밀번호는 환경변수로 설정해야 합니다. 로컬 기본 비밀번호에 의존하지 않습니다.
- Railway 컨테이너 내부 H2 파일은 Volume 등 영구 저장 설정이 없으면 재배포 시 유지되지 않을 수 있습니다. 저장 위치와 마운트 경로를 확인합니다.
- Discord는 Railway에 `DISCORD_WEBHOOK_URL`을 등록한 뒤 적용·재배포합니다. 로컬 PowerShell 환경변수는 클라우드로 전달되지 않습니다.

웹후크 설정·전송 확인은 [실시간 주문 알림](order-notifications.md)을 참고하세요. 소스·채팅·스크린샷에 실제 웹후크 URL이나 관리자 토큰을 남기지 않습니다.

## 협업 규칙

- `dev`에서 `feature/{작업명}`을 만들고 `dev`로 PR을 엽니다.
- 최신 `dev`를 반영하고 충돌 해결 후 검증합니다. 공통 파일 충돌은 한쪽 전체를 덮어쓰지 말고 양쪽 기능을 유지합니다.
- 팀의 리뷰·승인 규칙을 충족한 뒤 통합 담당자가 머지합니다. force push는 하지 않습니다.
- PR은 [PR 템플릿](../.github/pull_request_template.md)을 사용합니다. 머지 완료 뒤 작업 브랜치를 정리합니다.

| 커밋 타입 | 용도 |
|---|---|
| `feat` | 기능 추가 |
| `fix` | 버그 수정 |
| `refactor` | 동작 변경 없는 코드 개선 |
| `test` | 테스트 |
| `docs` | 문서 |
| `chore` | 빌드·설정·환경 |

형식은 `타입: 내용`입니다.

| 대상 | 규칙 | 예 |
|---|---|---|
| 변수·JSON 필드 | camelCase | `deliveryDate` |
| 직접 작성하는 함수·메서드 | snake_case | `calculate_delivery_date()` |
| 클래스·React 컴포넌트 | PascalCase | `OrderService` |
| DB 컬럼 | snake_case | `delivery_date` |

React Hook, 프레임워크 오버라이드, Spring Data 파생 쿼리 등은 해당 프레임워크 규칙을 따릅니다.

## 후속 논의

아래는 현재 구현을 변경하려면 팀 합의가 필요한 항목입니다. 완료된 기능을 다시 미구현으로 표시하지 않고, 변경 제안과 담당·결정 결과는 Issues 또는 팀 WBS에 남깁니다.

| 항목 | 현재 구현·논의점 |
|---|---|
| 토큰 저장·수명 | `sessionStorage`, 기본 1시간·최대 100개. 최종 운영 정책 합의 |
| 인증 보완 | 서버 로그아웃 API·로그인 시도 제한 없음. 도입 범위 합의 |
| 영구 저장·운영 설정 | H2 Volume 또는 별도 DB, 운영 프로필·비밀번호 관리 방식 합의 |
| 다중 서버·알림 유실 | 토큰·큐가 서버 메모리 기반. 공유 저장소·이벤트 재생 도입 여부 합의 |
| 오류·명세 | 구현된 `POST /api/orders`, 페이지 응답, 오류 코드·필드명을 Notion 명세와 동기화 |
| 데이터 정책 | 상태 기본값·가격·수량 DB 제약, 삭제된 상품 오류 상태, 기본 상품 구성 검토 |
| 팀 정보 | 담당자·세부 일정·WBS 상태 갱신 |
