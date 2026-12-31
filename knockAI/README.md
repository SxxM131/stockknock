> 통합 배포 및 실행 순서는 [루트 README](../README.md)를 따르세요. Spring이 먼저 DB 테이블을 만들며 /health 이외의 요청은 X-Internal-Token 헤더가 필요합니다. 아래는 기존 개발 기록입니다.

# StocKKnock AI Service (FastAPI)

StocKKnock의 AI 및 데이터 처리 서비스를 담당하는 FastAPI 애플리케이션입니다.

프론트엔드는 이 서비스를 직접 호출하지 않습니다. Spring Boot(`knockBE`)가 `FASTAPI_BASE_URL`로 내부 호출합니다.

## 주요 기능

- **주가 서비스**: Yahoo Finance, Alpha Vantage, Twelve Data를 통한 주가 조회 및 업데이트
- **AI 서비스**: OpenAI GPT를 활용한 채팅, 포트폴리오 분석, 시장 브리핑, 유튜브 영상 분석
- **뉴스 서비스**: 뉴스 수집 및 AI 분석

채팅 · 포트폴리오 분석 · 시장 브리핑 · 유튜브 분석은 **동일 패턴**이다. FastAPI가 OpenAI를 호출하고, Spring은 FastAPI를 우선 호출한 뒤 5xx/timeout/연결 실패 시에만 `GPTClientService`로 폴백한다. 400/422/429는 폴백하지 않는다.

## 시작하기

### 1. 가상 환경 생성 및 활성화

```bash
python -m venv venv
source venv/bin/activate  # Windows: venv\Scripts\activate
```

### 2. 의존성 설치

```bash
pip install -r requirements.txt
```

### 3. 환경 변수 설정

`.env.example`을 참고하여 `.env` 파일을 생성하고 필요한 API 키를 설정하세요.

```bash
cp .env.example .env
# .env 파일 편집
```

### 4. 서버 실행

```bash
uvicorn app.main:app --reload --port 8000
```

서버는 `http://localhost:8000`에서 실행됩니다. 프론트엔드는 이 주소를 직접 호출하지 않고, Spring Boot가 `FASTAPI_BASE_URL`로 내부 호출합니다.

Render 배포는 Python Native가 아니라 Docker(`python:3.11-slim`)를 쓴다. 대시보드 절차와 환경변수: [docs/RENDER_DEPLOY.md](../docs/RENDER_DEPLOY.md).

### 5. API 엔드포인트

내부 서비스입니다. **프론트엔드는 이 API를 직접 호출하지 않습니다.**
모든 브라우저 요청은 Spring Boot를 거칩니다.

#### 주가 서비스

- `GET /api/stock/{symbol}/price` - 현재 주가 조회
- `POST /api/stock/{symbol}/update` - 주가 업데이트
- `POST /api/stock/update-all` - 모든 주식 가격 업데이트

#### AI 서비스 (4개 모두 동일 패턴)

| 엔드포인트 | 역할 |
|---|---|
| `POST /api/ai/chat` | AI 채팅 (문맥 유지) |
| `POST /api/ai/analyze-portfolio` | 포트폴리오 AI 분석 |
| `POST /api/ai/market-briefing` | 오늘의 시장 브리핑 생성 |
| `POST /api/ai/analyze-youtube` | 유튜브 영상 AI 분석 |

스키마: `app/schemas.py`. 유튜브는 분석 결과(요약/종목/톤)만 반환하고, 자막 원문 저장은 Spring이 하지 않는다.

#### 뉴스 서비스

- `POST /api/news/collect/{stock_symbol}` - 주식 심볼별 뉴스 수집
- `POST /api/news/collect-general` - 일반 주식 뉴스 수집
- `POST /api/news/analyze/{news_id}` - 뉴스 AI 분석

### 6. 테스트 방법

```bash
# knockAI FastAPI 단위 테스트
cd knockAI && python -m unittest tests.test_ai_api -v

# Spring FastAPI 클라이언트 / GPT 폴백 단위 테스트
cd knockBE && ./gradlew test \
  --tests com.sxxm.stockknock.common.service.FastApiServiceTest \
  --tests com.sxxm.stockknock.news.service.MarketBriefingServiceFallbackTest \
  --tests com.sxxm.stockknock.youtube.service.YoutubeServiceFallbackTest
```

실기동 (knockAI 컨테이너 정지 후 폴백 경로):

```bash
INTERNAL_TRIGGER_ENABLED=true ./scripts/verify-fastapi-fallback.sh
```

절차와 실행 결과: [docs/MANUAL_FALLBACK_TEST.md](../docs/MANUAL_FALLBACK_TEST.md)

검증 후:

```bash
INTERNAL_TRIGGER_ENABLED=false docker compose up -d knockbe
```

## 데이터베이스

PostgreSQL 데이터베이스를 Spring Boot와 공유합니다. 동일한 스키마를 사용합니다.

## 개발

### 코드 구조

```
knockAI/
├── app/
│   ├── main.py           # FastAPI 앱 진입점
│   ├── database.py       # 데이터베이스 연결
│   ├── models.py         # SQLAlchemy 모델
│   ├── schemas.py        # Pydantic 스키마
│   ├── exceptions.py     # AIProviderError
│   ├── api/              # API 라우터
│   │   ├── stock.py
│   │   ├── ai.py
│   │   ├── news.py
│   │   ├── market_briefing.py
│   │   └── youtube_analysis.py
│   └── services/         # 비즈니스 로직
│       ├── stock_service.py
│       ├── ai_service.py
│       └── news_service.py
├── tests/
│   └── test_ai_api.py
├── Dockerfile
├── .dockerignore
├── requirements.txt
└── README.md
```
