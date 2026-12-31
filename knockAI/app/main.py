from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from app.api import stock, ai, news, market_briefing, youtube_analysis
import os
import secrets
from app.exceptions import AIProviderError
import logging

logger = logging.getLogger(__name__)

# Spring JPA owns the shared schema. Never create competing tables here.
internal_token = os.getenv("INTERNAL_API_TOKEN", "")
if len(internal_token) < 32:
    raise RuntimeError("INTERNAL_API_TOKEN must contain at least 32 characters")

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


@app.middleware("http")
async def require_internal_token(request: Request, call_next):
    if request.url.path != "/health" and not secrets.compare_digest(
        request.headers.get("X-Internal-Token", "").encode(), internal_token.encode()
    ):
        return JSONResponse(status_code=401, content={"detail": "Unauthorized"})
    return await call_next(request)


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
