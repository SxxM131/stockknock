# Render 분리 배포 설정

기본 경로는 [루트 README](../README.md)의 Docker Compose입니다. 별도 호스팅을 유지할 때는 아래 순서로 설정하세요.

1. PostgreSQL 전용 DB를 준비합니다. 기존 DB는 백업과 스키마 호환성 검증을 먼저 진행하세요. 두 서비스가 같은 DB에 연결해야 합니다.
2. Spring 서비스의 루트는 `knockBE`, 빌드는 해당 Dockerfile입니다. `SPRING_PROFILES_ACTIVE=prod`, `DB_URL=jdbc:postgresql://HOST:5432/DB`, `DB_USERNAME`, `DB_PASSWORD`, `DB_SSLMODE=require`, `SKJWT_SECRET`, `INTERNAL_API_TOKEN`, `TZ=Asia/Seoul`을 등록하세요. /health를 확인합니다.
3. AI 서비스의 루트는 `knockAI`, 빌드는 해당 Dockerfile입니다. `DATABASE_URL=postgresql://USER:PASSWORD@HOST:5432/DB?sslmode=require`, 동일한 `INTERNAL_API_TOKEN`, `TZ=Asia/Seoul`을 등록하세요. URI 사용자명과 비밀번호의 특수문자는 퍼센트 인코딩합니다. /health는 프로세스 상태만 확인합니다.
4. Spring의 `FASTAPI_BASE_URL`을 AI 서비스 내부 주소로 지정합니다. 두 서비스에 OPENAI_API_KEY와 GPT_MODEL을, AI에 NEWS_API_KEY를, Spring에 YOUTUBE_API_KEY·ADMIN_USER_ID·메일 설정을 등록합니다.
5. 정적 사이트의 루트는 `knockFE`, 빌드는 `npm ci && npm run build`, 게시 폴더는 `dist`입니다. Node 22.12 이상을 사용하고 빌드 전에 `VITE_API_BASE_URL=https://백엔드주소/api`를 등록합니다. SPA 경로는 /index.html로 rewrite합니다.
6. Spring의 `CORS_ALLOWED_ORIGINS`에 프런트엔드 HTTPS 출처를 입력하고 재배포합니다. 자동 수집을 위해 상시 실행되는 Spring 인스턴스를 하나 유지합니다.

---

## 이전 배포 기록

아래 내용은 과거 장애 조사 기록으로, 설정은 위 절차를 우선하세요.

# Render 배포 가이드

대상 서비스: `stockknockAI` (`https://stockknockai.onrender.com`), `stockknockBE` (`https://stockknockbe.onrender.com`).
리포는 모노레포다. Root Directory를 각 서비스 폴더로 둔다.

---

## knockAI — Docker 런타임 전환

Python Native는 Render 기본 인터프리터가 3.14라 `pydantic-core==2.23.4` 휠이 없고, 소스 컴파일(Cargo)이 읽기 전용 FS에서 실패한다. `knockAI/Dockerfile`은 `python:3.11-slim`을 쓰므로 Docker로 바꾼다.

2026-09-11 확인: 서비스 `runtime` 은 아직 `python` 이다 (`buildCommand: pip install -r requirements.txt`). 아래 체크리스트를 대시보드에서 직접 수행해야 한다. MCP/API로는 Runtime을 바꿀 수 없다.

`main`에 Dockerfile은 이미 있다. DB가 죽어 있어도 `/health`가 뜨려면 `create_all` 가드가 들어간 커밋을 푸시한 뒤 Docker로 재배포한다.

### 대시보드 체크리스트

1. [ ] [stockknockAI Settings](https://dashboard.render.com/web/srv-d9ksjc37uimc7383qfug) 연다
2. [ ] **Runtime / Environment** 를 **Docker** 로 변경한다 (Python 이 아님)
3. [ ] **Root Directory** = `knockAI`
4. [ ] **Dockerfile Path** = `./Dockerfile` (Root Directory 기준)
5. [ ] **Docker Context** 는 비워 두거나 `.` (Root Directory와 동일)
6. [ ] Native용 **Build Command** (`pip install -r requirements.txt`) 와 **Start Command** (`uvicorn ...`) 는 Docker 모드에서 쓰이지 않는다. 비우거나 무시됨을 확인
7. [ ] 환경변수가 남아 있는지 확인 (아래 체크리스트)
8. [ ] **Save** 후 **Manual Deploy → Deploy latest commit** (또는 다음 푸시)

로컬에서 먼저 (`knockAI/.dockerignore`가 `venv/`를 빼므로 빌드 컨텍스트는 ~80KB다):

```bash
cd knockAI
docker build -t knockai-test .
docker run --rm -p 8000:8000 \
  -e PORT=8000 \
  -e OPENAI_API_KEY \
  -e DATABASE_URL=sqlite:////tmp/knockai.db \
  knockai-test
curl -sf http://localhost:8000/health
# {"status":"healthy"}
```

`DATABASE_URL` 없이 기동하면 `app/database.py`가 import 시점에 실패한다. 사용자 예시의 `docker run`에 `DATABASE_URL`을 반드시 넣는다. Render에는 기존 `DATABASE_URL`을 유지한다. DB 호스트가 죽어 있어도 `/health`는 응답한다 (테이블 생성 실패는 로그만 남김).

### 로컬 검증 기록 (2026-09-11)

| 항목 | 결과 |
|---|---|
| 베이스 이미지 | `python:3.11-slim` |
| `pydantic-core==2.23.4` | `cp311` manylinux 휠 (`x86_64` / `aarch64`) |
| `numpy==2.0.2` | `cp311` manylinux 휠 |
| `pandas==2.2.3` | `cp311` manylinux 휠 |
| `docker build -t knockai-test .` | 성공, pip가 Cargo/소스 컴파일 없이 휠만 설치 |
| `GET /health` | `{"status":"healthy"}` HTTP 200 |
| 바인딩 | `Uvicorn running on http://0.0.0.0:8000` (`PORT=8000`) |

런타임 전환은 Render MCP로 바꿀 수 없다. Settings에서 Docker로 바꾼 뒤 재배포해야 한다.

### knockAI 환경변수

| 변수 | 필수 | 설명 |
|---|---|---|
| `PORT` | Render 주입 | Dockerfile `CMD`가 `${PORT}`에 바인딩. 대시보드에서 덮어쓰지 말 것 |
| `DATABASE_URL` | 예 | knockBE와 같은 RDS `postgresql://...` (`sslmode=require`) |
| `OPENAI_API_KEY` | 예 | FastAPI OpenAI 호출 |
| `GPT_MODEL` | 권장 | 기본 `gpt-4o-mini` |
| `DB_SSLMODE` | 선택 | URL에 sslmode가 없을 때만 `require` |
| `ALPHA_VANTAGE_API_KEY` | 선택 | |
| `TWELVE_DATA_API_KEY` | 선택 | |
| `NEWS_API_KEY` | 선택 | |
| `YAHOO_FINANCE_ENABLED` | 선택 | `false` 가능 |

---

## knockBE — AWS RDS 전환 (빈 DB로 새로 시작)

**운영 영향:** Supabase 프로젝트(`db.lrgnxguazcusxhttinfi.supabase.co`)는 삭제되어 복구 불가하다. 사용자·포트폴리오·관심종목·뉴스·유튜버 분석은 전부 유실된 것으로 간주한다. 기존 사용자는 **재가입**해야 한다. 데이터 마이그레이션은 하지 않는다.

이미 Docker 런타임이다. Root Directory `knockBE`, Dockerfile `./Dockerfile`, `0.0.0.0`/`$PORT` 바인딩.

2026-09-11 기준 실패 원인: `SPRING_PROFILES_ACTIVE=supabase` 인데 위 호스트 DNS 실패. AWS RDS는 아직 미프로비저닝. Render Postgres도 없음.

`application-supabase.properties` 는 deprecated. 리네이밍(`aws` 등)은 범위가 커서 보류(파일 상단 TODO). Render는 **`prod`** 프로필을 쓴다.

### 스키마 생성 방식

Flyway 스크립트(`db/migration/`)는 없다. `schema.sql`은 참고용이며 엔티티보다 뒤처질 수 있다 (`market_briefing.status` 등). 빈 RDS에 `schema.sql`을 먼저 실행하지 말 것.

`prod` 기본값: `spring.jpa.hibernate.ddl-auto=${JPA_DDL_AUTO:update}`. 최초 기동 시 Hibernate가 `@Entity` 기준으로 테이블을 만든다.

엔티티 → 테이블 (17개, README 목록 + 연관 테이블):

| 엔티티 | 테이블 |
|---|---|
| `User` | `users` |
| `Stock` | `stocks` |
| `StockPriceHistory` | `stock_price_history` |
| `Portfolio` | `portfolio` |
| `PortfolioItem` | `portfolio_item` |
| `PortfolioAnalysis` | `portfolio_analysis` |
| `Watchlist` | `watchlist` |
| `PriceAlert` | `price_alert` |
| `News` | `news` |
| `NewsAnalysis` | `news_analysis` |
| `NewsStockRelation` | `news_stock_relation` |
| `MarketBriefing` | `market_briefing` |
| `AIConversation` | `ai_conversation` |
| `YoutubeChannel` | `youtube_channels` |
| `YoutubeVideo` | `youtube_videos` |
| `YoutubeVideoAnalysis` | `youtube_video_analyses` |
| `EmailVerification` | `email_verification` |

운영에서 `update`를 계속 두면 스키마 드리프트 위험이 있다. 최초 기동 성공 후 Render에서 `JPA_DDL_AUTO=validate` 로 바꾸고 재시작한다.

### RDS 엔드포인트 확보 후 절차

엔드포인트가 나오기 전에는 Environment를 바꾸거나 재배포하지 않는다.

1. [ ] RDS 콘솔에서 Endpoint, Port(5432), DB name, username, password 확인
2. [ ] 인스턴스가 **Publicly accessible** 인지 확인 (Render Free는 VPC 피어링 없음)
3. [ ] 보안 그룹 인바운드 **5432**: Render 아웃바운드 IP, 없으면 임시 `0.0.0.0/0` (이후 축소)
4. [ ] [stockknockBE Environment](https://dashboard.render.com/web/srv-d9lm3vnlk1mc739109k0) 에서 교체:
   - `SPRING_PROFILES_ACTIVE` = `prod` (`supabase` 제거)
   - `DB_URL` = `jdbc:postgresql://<rds-endpoint>:5432/<dbname>?sslmode=require`
   - `DB_USERNAME` / `DB_PASSWORD`
   - `JPA_DDL_AUTO` 미설정(기본 `update`) 또는 `update`
5. [ ] `stockknockAI` 의 `DATABASE_URL` 도 같은 RDS로:
   `postgresql://<username>:<password>@<rds-endpoint>:5432/<dbname>?sslmode=require`
6. [ ] Manual Deploy (또는 저장 시 재시작)
7. [ ] 배포 로그에서 확인할 것:
   - `DB 연결 성공. jdbcUrl=jdbc:postgresql://...`
   - Hibernate schema (`org.hibernate.tool.schema`) 테이블 생성
   - `Started StockknockApplication in ... seconds`
   - 실패 시: `DB 연결 실패. DB_URL을 확인하세요: ...` (기존 스택트레이스는 그대로)
8. [ ] `curl -sf https://stockknockbe.onrender.com/api/news/recent?days=1`
9. [ ] 기동 성공·스키마 확인 후 `JPA_DDL_AUTO=validate` 로 전환하고 재시작

### 시드 / 초기 데이터 체크리스트

스키마만 있고 행이 없어도 **서버는 기동**한다. 기능별로 빈 상태가 다르다.

| 데이터 | 자동 생성? | 첫 배포 후 |
|---|---|---|
| `users` | 없음 | 회원가입으로 재가입 |
| `stocks` / `stock_price_history` | 포트폴리오·관심종목·알림 추가 시 `StockService`가 symbol로 행 생성 | 사전 시드 불필요 |
| `portfolio` / `watchlist` / `price_alert` | 없음 | 로그인 후 사용자가 다시 등록 |
| `news` / `market_briefing` / `ai_conversation` | 스케줄러·API가 이후 생성 | 사전 시드 불필요 |
| `youtube_channels` | **없음** (ddl-auto는 INSERT 안 함) | 아래 화이트리스트를 실제 `UC...` ID로 다시 넣어야 크롤러가 동작 |

유튜버 채널 (예전 `schema.sql` 시드, channel_id는 플레이스홀더라 **실ID로 교체**):

- 삼프로TV (국내주식)
- 신사임당 (국내주식)
- 슈카월드 (거시경제)
- 부꾸미 (국내주식)
- 주식읽는남자 (국내주식)
- 소수몽키 (미국주식)
- 투자의 신 (거시경제)
- 박교수 (미국주식)

방법: 가입 → JWT → `POST /api/admin/youtube/channels` body `{ "channelId", "channelName", "category", "isActive": true }` (`YOUTUBE_API_KEY` 필요). 또는 RDS에 SQL INSERT.

### knockBE 환경변수

| 변수 | 필수 | 설명 |
|---|---|---|
| `PORT` | Render 주입 | `java -Dserver.port=${PORT}` |
| `SPRING_PROFILES_ACTIVE` | 예 | **`prod`** (supabase 쓰지 말 것) |
| `DB_URL` | 예 | `jdbc:postgresql://<rds-endpoint>:5432/<dbname>?sslmode=require` |
| `DB_USERNAME` | 예 | |
| `DB_PASSWORD` | 예 | |
| `DB_SSLMODE` | 선택 | 기본 `require` (prod Hikari). URL 쿼리와 함께 써도 됨 |
| `JPA_DDL_AUTO` | 선택 | 기본 `update`. 안정화 후 `validate` |
| `SKJWT_SECRET` | 예 | 64 bytes 이상. DB가 비면 기존 JWT는 의미 없음(재가입) |
| `OPENAI_API_KEY` | 예 | FastAPI 장애 시 GPT 폴백 |
| `GPT_MODEL` | 권장 | `gpt-4o-mini` |
| `FASTAPI_BASE_URL` | 예 | 예: `https://stockknockai.onrender.com` |
| `YOUTUBE_API_KEY` | 유튜버 브리핑 | |
| `INTERNAL_TRIGGER_ENABLED` | 운영 `false` | prod 프로필은 코드에서 강제 false |
| `CORS_ALLOWED_ORIGINS` | 배포 시 | 프론트 도메인 |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | 선택 | |
| `ALPHA_VANTAGE_API_KEY` / `TWELVE_DATA_API_KEY` | 선택 | |

---

## 필수 환경변수 체크리스트 (서비스 재생성 시)

### stockknockAI (Docker)

- [ ] Runtime = Docker, Root Directory = `knockAI`, Dockerfile = `./Dockerfile`
- [ ] `DATABASE_URL` (knockBE와 **같은 RDS**, `sslmode=require`)
- [ ] `OPENAI_API_KEY`
- [ ] `GPT_MODEL`

### stockknockBE (Docker)

- [ ] Runtime = Docker, Root Directory = `knockBE`, Dockerfile = `./Dockerfile`
- [ ] `SPRING_PROFILES_ACTIVE=prod`
- [ ] `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` (살아 있는 RDS, `sslmode=require`)
- [ ] `JPA_DDL_AUTO` 최초 `update` → 이후 `validate`
- [ ] `SKJWT_SECRET`
- [ ] `OPENAI_API_KEY`
- [ ] `FASTAPI_BASE_URL`
- [ ] `INTERNAL_TRIGGER_ENABLED` 미설정 또는 `false`

배포 후:

```bash
curl -sf https://stockknockai.onrender.com/health
# knockBE 는 살아 있는 RDS가 붙은 뒤에야 기동한다
curl -sf https://stockknockbe.onrender.com/api/news/recent?days=1
```
