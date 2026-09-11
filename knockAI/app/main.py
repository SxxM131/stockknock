from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from app.api import stock, ai, news, market_briefing, youtube_analysis
from app.database import engine, Base
from app.exceptions import AIProviderError
import logging

logger = logging.getLogger(__name__)

# 테이블 생성은 기동을 막지 않는다. DB가 없어도 /health 가 응답해야 Render 포트 스캔이 통과한다.
try:
    Base.metadata.create_all(bind=engine)
except Exception:
    logger.exception("DB 테이블 생성 실패 — 프로세스는 계속 기동한다")

app = FastAPI(
    title="StocKKnock AI Service",
    description="FastAPI 기반 AI 및 데이터 처리 서비스 (Spring Boot 내부 호출 전용)",
    version="1.0.0"
)

# CORS는 추가하지 않는다.
# 브라우저는 Spring Boot만 호출하고, Spring → FastAPI 는 서버 간 통신이다.


@app.exception_handler(AIProviderError)
async def ai_provider_error_handler(request: Request, exc: AIProviderError):
    return JSONResponse(
        status_code=exc.status_code,
        content={"detail": exc.public_message},
    )


# 라우터 등록
app.include_router(stock.router)
app.include_router(ai.router)
app.include_router(news.router)
app.include_router(market_briefing.router)
app.include_router(youtube_analysis.router)


@app.get("/")
async def root():
    return {
        "message": "StocKKnock AI Service",
        "version": "1.0.0",
        "status": "running"
    }


@app.get("/health")
async def health():
    return {"status": "healthy"}
