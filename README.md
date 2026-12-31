# StocKKnock

국내·미국 종목의 저장 시세, 원화 포트폴리오, 가격 알림, 뉴스와 AI 브리핑을 제공하는 개인 프로젝트입니다. 시세는 공급자 응답에 따라 지연되거나 누락될 수 있습니다. 자동 매매 기능은 없습니다.

## 설치와 실행

Docker Engine과 Docker Compose v2 이상, OpenSSL이 필요합니다. 저장소 루트에서 실행하세요. 기존 .env가 있다면 백업하고 누락된 항목만 추가하세요.

```bash
cp -n .env.example .env
chmod 600 .env
openssl rand -hex 32  # DB_PASSWORD
openssl rand -hex 48  # SKJWT_SECRET
openssl rand -hex 32  # INTERNAL_API_TOKEN
```

세 출력값을 각각 루트 .env에 저장합니다. DB 비밀번호는 연결 URL에 그대로 들어가므로 16진수 사용을 권장합니다. API 키 없이도 회원가입, 보유 종목 관리, 관심 종목, 공개 시세 조회를 실행할 수 있습니다.

```bash
docker compose config -q
docker compose up -d --build
docker compose ps
curl -fsS http://localhost:3000/health
```

첫 빌드와 서버 시작에 시간이 걸립니다. health 응답이 오기 전에는 일시적으로 502가 날 수 있습니다. [로그인 화면](http://localhost:3000/login)에서 회원가입한 뒤 포트폴리오에 종목을 추가하세요. `docker compose logs --tail 100 knockbe knockai`로 오류를 확인할 수 있습니다.

## 구성과 환경변수

기본 배포는 React 19 + Nginx → Spring Boot 3.3.5(Java 17) → FastAPI(Python 3.11)와 PostgreSQL 16 순으로 연결됩니다. Compose는 호스트의 127.0.0.1에 웹 포트만 엽니다. 브라우저는 같은 주소의 /api를 사용합니다. Spring이 공유 DB 스키마를 생성하며 FastAPI는 직접 테이블을 생성하지 않습니다.

| 루트 .env | 용도 |
|---|---|
| DB_PASSWORD | 필수. PostgreSQL 초기 비밀번호. 기존 볼륨의 계정은 파일 변경만으로 갱신되지 않습니다. |
| SKJWT_SECRET | 필수. UTF-8 기준 최소 64바이트. 변경하면 기존 JWT가 무효화됩니다. |
| INTERNAL_API_TOKEN | 필수. Spring과 FastAPI만 공유하는 32자 이상의 별도 난수. FastAPI의 /health 외 모든 경로에 필요합니다. |
| WEB_PORT / CORS_ALLOWED_ORIGINS | 기본 3000 / http://localhost:3000. 공개 시 HTTPS 출처를 정확히 등록합니다. 여러 주소는 쉼표로 구분합니다. |
| ADMIN_USER_ID | 기본 0으로 관리자 없음. 가입한 운영자의 users.id 숫자를 설정합니다. |
| OPENAI_API_KEY / GPT_MODEL | AI 채팅·분석·브리핑에 사용합니다. 모델 기본값은 gpt-4o-mini입니다. 일부 장애 시 Spring이 직접 GPT를 호출합니다. |
| NEWS_API_KEY | NewsAPI 기사 수집용입니다. 값이 없으면 수집을 건너뜁니다. |
| YOUTUBE_API_KEY | YouTube Data API v3 수집용입니다. 관리자 채널 등록도 필요합니다. |
| MAIL_USERNAME / MAIL_PASSWORD | Gmail 발신 주소와 앱 비밀번호입니다. 이메일 변경 인증에 필요합니다. |
| NOTIFICATION_EMAIL_ENABLED | true이면 가격 알림도 메일로 보냅니다. 기본 false에서는 앱에서 상태만 확인합니다. |
| ALPHA_VANTAGE_API_KEY / TWELVE_DATA_API_KEY | 보조 시세 공급자 설정입니다. 기본 Spring 예약 수집은 Yahoo Finance를 사용합니다. |

**개별 실행 시** Compose 루트 .env와 서비스별 .env는 별개입니다. PostgreSQL에 전용 빈 DB를 만든 후 knockBE/.env.example과 knockAI/.env.example을 각각 같은 폴더의 .env로 복사합니다. DB_URL은 JDBC URL, DB_USERNAME과 DB_PASSWORD는 DB 계정, DATABASE_URL은 동일 DB의 PostgreSQL URI로 설정합니다. 두 서비스의 INTERNAL_API_TOKEN을 맞추고 Spring의 FASTAPI_BASE_URL을 http://localhost:8000 으로 지정하세요. 로컬 셸에서 읽을 값에 공백이나 특수문자가 있으면 작은따옴표로 감싸세요.

```bash
# 별도 터미널 세 개에서 각각 저장소 루트를 기준으로 실행
cd knockBE && set -a && . ./.env && set +a && TZ=Asia/Seoul ./gradlew bootRun
cd knockAI && python3.11 -m venv .venv && . .venv/bin/activate && python -m pip install -r requirements.txt && TZ=Asia/Seoul python -m uvicorn app.main:app --port 8000
cd knockFE && npm ci && npm run dev
```

개발 화면은 http://localhost:5173 이며 Vite가 /api를 8080으로 전달합니다. 분리 호스팅 시에만 빌드 전에 VITE_API_BASE_URL을 https://api.example.com/api 형태로 지정합니다. VITE_ 변수에는 비밀값을 넣지 마세요.

## 데이터와 운영 범위

- 신규 빈 stocks 테이블에 국내 22개, 미국 2개 종목을 등록합니다. 기존 종목 데이터는 덮어쓰지 않습니다. 기준 목록은 knockBE의 StockCatalog.java입니다.
- 시세 이력이 비어 있으면 기동 약 30초 후 최초 수집을 시도합니다. 평일 한국 09:00–15:30과 뉴욕 09:30–16:00에 분 단위로 요청하며 한국 16:05에 추가 갱신합니다. 공휴일 별도 판정이나 수집 성공 보장은 없습니다.
- 원화 보유 종목에 시세가 없으면 평가와 분석을 대기합니다. 변동률 알림은 공급자의 전일 종가가 있을 때만 계산합니다. 30초마다 최근 5분 내 시세로 검사합니다.
- 한국 시간 08:15, 13:15, 18:15에 뉴스 수집을 시도합니다. 최근 7일 기사에서 제목·본문·관련 종목 코드를 검색합니다. 평일 08:50 시장 브리핑에는 최근 24시간의 기사 제목을 최대 12개 전달합니다. AI 출력의 근거가 부족할 수 있어 원문과 대조하세요.
- 유튜브 채널은 자동으로 등록되지 않습니다. 08:30과 15:30 수집 전에 [운영자 체크리스트](needtodo.md)를 완료하세요.

## 테스트와 빌드

```bash
# Node 22.12+, JDK 17, Python 3.11
(cd knockFE && npm ci && npm run lint && npm run build)
(cd knockBE && ./gradlew test bootJar)
(cd knockAI && python3.11 -m venv .venv && .venv/bin/python -m pip install -r requirements.txt && .venv/bin/python -m unittest discover -s tests)
docker compose build
```

Docker 빌드에서도 린트, Spring 테스트와 Python 테스트를 실행합니다. 개별 산출물은 knockFE/dist와 knockBE/build/libs/stockknock-0.0.1-SNAPSHOT.jar입니다. Spring 테스트는 H2, AI 테스트는 모의 외부 응답을 사용합니다.

## 배포와 업데이트

1. Docker 호스트에 저장소를 배치하고 위 설치 절차를 따릅니다. 기존 DB는 백업 후 복제본에서 먼저 검증하세요. 기본 JPA 설정은 ddl-auto=update입니다. 참고용 db/schema.sql을 먼저 실행하지 마세요.
2. 호스트의 HTTPS 리버스 프록시에서 루트 전체를 127.0.0.1:3000으로 전달하고 Host를 유지하세요. 장시간 AI 요청을 위해 응답 대기 시간을 200초 이상으로 맞추세요. 내부 검증용 docker-compose.verify.yml은 운영에서 사용하지 마세요.
3. 공개 주소에서 /health, /login, /portfolio 새로고침과 가입을 확인합니다. 스케줄 중복을 방지하려면 백엔드는 한 인스턴스로 운영하세요.
4. 업데이트 시 백업 후 `docker compose up -d --build`를 실행합니다. 중지는 `docker compose down`을 사용하세요. -v 옵션은 DB 볼륨도 지웁니다.

별도 Render 배포는 [서비스별 설정](docs/RENDER_DEPLOY.md)을 참고하세요. 과거 FastAPI 단독 실행 문서와 quick_start.sh는 현재의 통합 배포 경로를 대체하지 않습니다.
