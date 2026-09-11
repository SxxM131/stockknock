from pydantic import BaseModel, Field
from typing import Optional
from datetime import datetime
from decimal import Decimal


class StockPriceResponse(BaseModel):
    symbol: str
    price: Optional[Decimal] = None  # 가격 조회 실패 시 null 허용
    open: Optional[Decimal] = None
    high: Optional[Decimal] = None
    low: Optional[Decimal] = None
    volume: Optional[int] = None
    timestamp: datetime

    class Config:
        from_attributes = True


class StockPriceUpdateRequest(BaseModel):
    symbol: str


class AIChatRequest(BaseModel):
    question: str = Field(..., min_length=1)
    conversation_type: Optional[str] = None
    user_id: int
    conversation_history: Optional[str] = None


class AIChatResponse(BaseModel):
    response: str
    conversation_type: Optional[str] = None


class NewsAnalysisRequest(BaseModel):
    news_id: int
    news_content: str


class NewsAnalysisResponse(BaseModel):
    summary: str
    sentiment: str
    impact_score: int
    ai_comment: str


class PortfolioAnalysisRequest(BaseModel):
    portfolio_summary: str = Field(..., min_length=1)
    user_investment_style: Optional[str] = None


class MarketBriefingRequest(BaseModel):
    date: str = Field(..., min_length=1)
    market_summary: Optional[str] = None


class MarketBriefingResponse(BaseModel):
    briefing: str


class YoutubeAnalysisRequest(BaseModel):
    channel_name: Optional[str] = None
    title: Optional[str] = None
    source_text: str = Field(..., min_length=1)


class YoutubeAnalysisResponse(BaseModel):
    summary: str
    key_stocks: list[str] = Field(default_factory=list)
    forecast_period: str
    sentiment: str
    ai_comment: str



