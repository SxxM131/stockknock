# FastAPI 장애 시 GPT 폴백 — 수동 검증

목적: knockAI가 죽었거나 5xx를 줄 때 시장 브리핑과 유튜버 분석이 Spring `GPTClientService` 폴백 경로를 타는지 확인한다. 실제 GPT 응답 품질은 보지 않는다. **폴백 코드 경로 진입**이 핵심이다.

재현 스크립트: `scripts/verify-fastapi-fallback.sh`  
로컬 로그(커밋 안 함): `scripts/.fallback-verify-logs/`

---

## 사전 준비

1. `knockBE/.env`, `knockAI/.env`를 만든다. 없으면 `.env.example`을 복사한다.
2. `OPENAI_API_KEY`가 없어도 된다. 더미 `sk-test-dummy`면 GPT 호출은 실패하지만, 로그에 `GPT 폴백 시도`가 나오면 경로 검증은 성공이다.
3. 실제 `SUCCESS` 저장까지 보려면 Spring(그리고 knockAI 정상 경로)의 `OPENAI_API_KEY`가 유효해야 한다.
4. 로컬 compose는 Postgres + knockAI + knockBE를 올린다. `INTERNAL_TRIGGER_ENABLED`는 **검증할 때만** `true`.

```bash
export INTERNAL_TRIGGER_ENABLED=true
INTERNAL_TRIGGER_ENABLED=true ./scripts/verify-fastapi-fallback.sh
```

트리거 API는 기본 비활성이다.

| 위치 | 기본값 |
|---|---|
| `knockBE/.env.example` | `INTERNAL_TRIGGER_ENABLED=false` |
| `application.properties` | `app.internal-trigger.enabled=${INTERNAL_TRIGGER_ENABLED:false}` |
| `application-prod.properties` | `app.internal-trigger.enabled=false` (환경 변수로 켤 수 없음) |

검증이 끝나면 스크립트가 `INTERNAL_TRIGGER_ENABLED=false`로 knockbe를 다시 올린다. 스택을 내리려면 `docker compose down`.

---

## 트리거 API

`INTERNAL_TRIGGER_ENABLED=true`이고 Spring이 그 값으로 기동된 뒤에만 컨트롤러가 등록된다.

```bash
curl -X POST "http://localhost:8080/api/internal/fallback-verify/market-briefing?forceRefresh=true"
curl -X POST "http://localhost:8080/api/internal/fallback-verify/youtube"
```

- 시장 브리핑: 오늘 전역 캐시를 `forceRefresh=true`로 지운 뒤 `generateTodayGlobalBriefing()` 실행.
- 유튜브: 자막 API 없이 PENDING fixture(`fallback-verify-video`)를 넣고 고정 본문으로 분석. 응답에 `transcriptStored: false`.

인증: 플래그가 켜져 있으면 `permitAll`이다. 네트워크 제한은 아래 보안 노트를 본다.

---

## 상태값 정책

폴백 전용 상태값은 없다. FastAPI 성공과 GPT 폴백 성공을 DB에서 구분하지 않는다.

| 결과 | `market_briefing.status` | content |
|---|---|---|
| FastAPI 또는 GPT 성공 | `SUCCESS` | 본문 저장 |
| FastAPI·GPT 모두 실패 | `FAILED` | `null` (사용자에게 노출하지 않음) |

유튜브도 전용 폴백 상태는 없다. 분석 성공 시 `youtube_videos.analysis_status=SUCCESS` 및 `youtube_video_analyses` 행 저장, 완전 실패 시 `FAILED`이고 분석 행은 없다.

### 유튜브 자막 정책

트리거 응답에 `transcriptStored: false`를 넣는다. `youtube_video_analyses`에는 summary / key_stocks / forecast_period / sentiment / ai_comment만 있고 자막 원문 컬럼은 없다.

---

## cause 표

| cause | 의미 | GPT 폴백 |
|---|---|---|
| CONNECTION | knockAI 프로세스/DNS/포트 연결 실패 (TCP connect timeout 포함) | 예 |
| TIMEOUT | 응답 대기(읽기) 시간 초과 | 예 |
| HTTP_SERVER | FastAPI/OpenAI 5xx | 예 |
| HTTP_CLIENT (400/422/429) | 잘못된 요청, rate limit | 아니오 |

`market_briefing.user_id=0`, 오늘 날짜. 상태값 정책은 위를 따른다.

---

## 기대 로그 예시

knockAI 정지 후 브리핑:

```
FastAPI AI 호출 시도 uri=/api/ai/market-briefing
FastAPI AI 호출 실패 uri=/api/ai/market-briefing cause=CONNECTION status=503: Query failed with NXDOMAIN
[시장 브리핑] FastAPI 실패, GPT 폴백 시도 (cause=CONNECTION, status=503)
```

knockAI 생존 + 더미 OpenAI 키 (5xx):

```
FastAPI AI 호출 시도 uri=/api/ai/market-briefing
FastAPI AI HTTP 오류 uri=/api/ai/market-briefing cause=HTTP_SERVER status=503
[시장 브리핑] FastAPI 실패, GPT 폴백 시도 (cause=HTTP_SERVER, status=503)
```

유튜브 (knockAI 정지):

```
FastAPI AI 호출 시도 uri=/api/ai/analyze-youtube
FastAPI AI 호출 실패 uri=/api/ai/analyze-youtube cause=CONNECTION status=503
[YouTube] FastAPI 실패, GPT 폴백 시도 videoId=fallback-verify-video (cause=CONNECTION, status=503)
```

---

## 실기동 결과 (2026-09-11 00:45–00:51 KST)

환경: Colima Docker, compose(postgres + knockai + knockbe), `OPENAI_API_KEY=sk-test-dummy`. 트리거 종료 후 HTTP 404 확인, `docker compose down`.

| 케이스 | 기대 cause | 실제 결과 | PASS/FAIL |
|---|---|---|---|
| knockai 다운 - 브리핑 | CONNECTION | `cause=CONNECTION status=503` (NXDOMAIN), GPT 폴백 시도, DB `FAILED` + content null | PASS |
| knockai 다운 - 유튜브 | CONNECTION | 동일하게 CONNECTION 폴백, `transcriptStored: false`, `analysisStatus=FAILED`, 분석 행 없음 | PASS |
| knockai 5xx - 브리핑 | HTTP_SERVER | knockAI 생존 + 더미 키 → FastAPI `503`, `cause=HTTP_SERVER`, GPT 폴백 시도, DB `FAILED` | PASS |
| knockai 정상 | (없음, SUCCESS) | 더미 키라 FastAPI가 5xx를 냄. 유효 키 성공 경로는 이번 실행에서 확인하지 않음 | SKIP |

집계: PASS=3, FAIL=0, SKIP=1.

knockai 정상 행의 SKIP은 FAIL이 아니다. 더미 키로 FastAPI 성공 경로를 만들 수 없어서 의도적으로 건너뛰었다.

### 알려진 이슈

1. **정상 키 SUCCESS 미검증.** 더미 키만 써서 FastAPI 성공 → `SUCCESS` 저장은 돌리지 않았다. 아래 "SUCCESS 경로 재검증"을 따른다.
2. **`docker compose stop knockai` 직후 DNS.** knockbe가 이미 떠 있는 동안 처음 정지했을 때는 Docker가 옛 IP로 TCP connect timeout(5s)을 냈고, 수정 전에는 클래스 이름 `ConnectTimeout` 때문에 `cause=TIMEOUT`으로 찍혔다. 연결 단계 타임아웃은 이제 `CONNECTION`으로 분류한다. knockbe를 재기동한 뒤에는 `NXDOMAIN`으로 바로 CONNECTION이 났다. 둘 다 폴백은 동작한다.
3. **트리거 인증.** 플래그 on이면 `permitAll`. 네트워크 제한은 아래 보안 노트.
4. **GPT 실패 로그.** 더미 키면 OpenAI가 남긴 `Incorrect API key provided: sk-test-*ummy`가 Spring 로그에 그대로 붙는다. 사용자 API 응답에는 이 문자열이 나가지 않는다.

---

## SUCCESS 경로 재검증

**현재 상태 (2026-09-11):** `OPENAI_API_KEY=sk-test-dummy`라 `knockai 정상`은 SKIP. FastAPI가 5xx를 주고 GPT 폴백 진입만 확인했다.

**언제 실행:** 실제 `OPENAI_API_KEY`를 확보한 뒤, **다음 배포 전**에 한 번. 이 리포에는 이슈 템플릿/TODO.md가 없어 이 섹션이 추적 항목이다.

### 체크리스트

- [ ] `knockAI/.env`와 `knockBE/.env`의 `OPENAI_API_KEY`를 유효 키로 교체한다
- [ ] `INTERNAL_TRIGGER_ENABLED=true docker compose up -d --build`
- [ ] knockai health: `curl -sf http://localhost:8000/health`
- [ ] 브리핑: `curl -X POST "http://localhost:8080/api/internal/fallback-verify/market-briefing?forceRefresh=true"`
- [ ] 응답 `status`가 `SUCCESS`, `hasContent`가 true
- [ ] knockbe 로그에 `FastAPI AI 호출 성공 uri=/api/ai/market-briefing` 또는 `FastAPI 응답 수신`
- [ ] 같은 로그에 `GPT 폴백 시도`와 `cause=` **없음**
- [ ] DB `market_briefing` (`user_id=0`, 오늘): `status=SUCCESS`, content 비어 있지 않음
- [ ] 유튜브: `curl -X POST "http://localhost:8080/api/internal/fallback-verify/youtube"` (knockai 생존 유지)
- [ ] 응답 `analysisStatus=SUCCESS`, `transcriptStored: false`
- [ ] `youtube_video_analyses`에 summary / key_stocks / forecast_period / sentiment / ai_comment만 있고 자막 컬럼 없음
- [ ] 끝나면 `INTERNAL_TRIGGER_ENABLED=false docker compose up -d knockbe` 후 트리거 404 확인

한 줄 재실행:

```bash
INTERNAL_TRIGGER_ENABLED=true ./scripts/verify-fastapi-fallback.sh
```

스크립트 live 구간에서 `FastAPI 성공 경로 (GPT 폴백 없음)`이 나오고 `knockai 정상`이 PASS여야 한다.

---

## 트리거 API 보안 노트

| 항목 | 상태 |
|---|---|
| 현재 방어 | `app.internal-trigger.enabled=false` (prod 고정, 환경 변수로 켤 수 없음) |
| 부재 | 네트워크 레벨 차단. nginx/ALB 등에서 `/api/internal/**` 외부 접근을 막아야 함 |
| 담당 | 인프라/배포 설정. 애플리케이션 코드만으로는 완결되지 않음 |

플래그가 실수로 `true`이면 `SecurityConfig`에서 `/api/internal/fallback-verify/**`가 `permitAll`이다.

### 애플리케이션 레벨 최소 방어 검토 (2026-09-11)

구현하지 않음. 근거:

- `@Profile("!prod")`는 prod에서 이미 `app.internal-trigger.enabled=false`로 컨트롤러가 등록되지 않으므로 중복이다.
- 로컬/내부 IP interceptor는 Docker 포트 매핑 시 remote IP가 `127.0.0.1`이 아니라 NAT 게이트웨이가 되어, 검증 스크립트(`curl localhost:8080`)가 막힌다.
- 앱 쪽 완결 방어는 기존 플래그 + prod 고정으로 충분하고, 외부 노출 차단은 프록시 책임으로 둔다.

코드 TODO: `SecurityConfig`, `FallbackVerifyController`.

---

## 검증 후 안전 조치

트리거 API는 검증이 끝나는 즉시 끈다. 2026-09-11 실기동에서는 `INTERNAL_TRIGGER_ENABLED=false`로 knockbe를 재기동한 뒤 같은 URL이 **HTTP 404**를 반환하는 것을 확인했고, 이어서 `docker compose down` 했다.

```bash
INTERNAL_TRIGGER_ENABLED=false docker compose up -d knockbe
# 확인: POST /api/internal/fallback-verify/market-briefing → 404
docker compose down   # 로컬 스택을 내릴 때
```

prod는 `application-prod.properties`에서 `app.internal-trigger.enabled=false`로 고정되어 있어 환경 변수로 켤 수 없다.

---

## 수동 순서 (스크립트 없이)

```bash
INTERNAL_TRIGGER_ENABLED=true docker compose up -d --build
curl -sf "http://localhost:8080/api/news/recent?days=1"
curl -sf "http://localhost:8000/health"

# 생존 (더미 키면 HTTP_SERVER 폴백)
curl -X POST "http://localhost:8080/api/internal/fallback-verify/market-briefing?forceRefresh=true"
docker compose logs knockbe --since 2m | grep -E '시장 브리핑|FastAPI AI'

docker compose stop knockai
curl -X POST "http://localhost:8080/api/internal/fallback-verify/market-briefing?forceRefresh=true"
curl -X POST "http://localhost:8080/api/internal/fallback-verify/youtube"
docker compose logs knockbe --since 2m | grep -E '시장 브리핑|YouTube|FastAPI AI'

docker compose start knockai
INTERNAL_TRIGGER_ENABLED=false docker compose up -d knockbe
```
