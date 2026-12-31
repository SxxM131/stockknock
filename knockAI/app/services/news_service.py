from typing import Optional
import asyncio
import httpx
from datetime import datetime, timedelta
from sqlalchemy.orm import Session
from sqlalchemy import select, and_
from app.models import News, NewsAnalysis, NewsStockRelation, Stock
from app.services.ai_service import AIService
import os
from dotenv import load_dotenv
import re

load_dotenv()


class NewsService:
    def __init__(self, db: Session):
        self.db = db
        self.news_api_key = os.getenv("NEWS_API_KEY", "")
        self.ai_service = AIService()

    async def collect_news_from_newsapi(self, query: str):
        """NewsAPI를 통해 뉴스 수집"""
        if not self.news_api_key:
            return

        async with httpx.AsyncClient(timeout=10.0) as client:
            response = await client.get(
                "https://newsapi.org/v2/everything",
                params={"q": query, "language": "ko", "sortBy": "publishedAt"},
                headers={"X-Api-Key": self.news_api_key},
            )
            response.raise_for_status()
            articles = response.json().get("articles", [])

        stocks = self.db.execute(select(Stock)).scalars().all()
        for article in articles:
            title = article.get("title")
            url = article.get("url") or ""
            if not title or not url.startswith(("https://", "http://")):
                continue
            if self.db.execute(select(News.id).where(News.url == url).limit(1)).first():
                continue
            published_at = self._parse_datetime(article.get("publishedAt") or "")
            if not published_at or published_at < datetime.now() - timedelta(days=7):
                continue
            news = News(title=title, content=article.get("content") or article.get("description") or "",
                        source=(article.get("source") or {}).get("name"), url=url, published_at=published_at)
            self.db.add(news)
            self.db.flush()
            text = (title + " " + news.content).casefold()
            for stock in stocks:
                if stock.name.casefold() in text or re.search(r"(?<![a-z0-9])" + re.escape(
                        stock.symbol.casefold()) + r"(?![a-z0-9])", text):
                    self.db.add(NewsStockRelation(news_id=news.id, stock_symbol=stock.symbol))
        self.db.commit()

    async def collect_news_for_stock(self, stock_symbol: str):
        """주식 심볼별 뉴스 수집"""
        stock = self.db.execute(
            select(Stock).where(Stock.symbol == stock_symbol)
        ).scalar_one_or_none()

        if not stock:
            return

        query = f"{stock.name} OR {stock_symbol}"
        await self.collect_news_from_newsapi(query)

    async def collect_general_stock_news(self):
        """일반 주식 뉴스 수집"""
        await self.collect_news_from_newsapi("주식 OR 증시 OR 투자")

    async def analyze_news(self, news_id: int) -> dict:
        """뉴스 AI 분석"""
        news = self.db.execute(
            select(News).where(News.id == news_id)
        ).scalar_one_or_none()

        if not news:
            return None

        # 이미 분석이 있으면 반환
        existing_analysis = self.db.execute(
            select(NewsAnalysis).where(NewsAnalysis.news_id == news_id)
        ).scalar_one_or_none()

        if existing_analysis:
            return {
                "summary": existing_analysis.summary,
                "sentiment": existing_analysis.sentiment,
                "impact_score": existing_analysis.impact_score,
                "ai_comment": existing_analysis.ai_comment
            }

        # AI 분석 수행
        news_content = f"{news.title}\n\n{news.content or ''}"
        analysis_result = self.ai_service.analyze_news(news_content)

        # 분석 결과 파싱
        summary = analysis_result[:200] + "..." if len(analysis_result) > 200 else analysis_result
        sentiment = self._determine_sentiment(analysis_result)
        impact_score = self._calculate_impact_score(analysis_result)

        # NewsAnalysis 저장
        analysis = NewsAnalysis(
            news_id=news_id,
            summary=summary,
            sentiment=sentiment,
            impact_score=impact_score,
            ai_comment=analysis_result,
            analyzed_at=datetime.now()
        )

        self.db.add(analysis)
        self.db.commit()

        return {
            "summary": summary,
            "sentiment": sentiment,
            "impact_score": impact_score,
            "ai_comment": analysis_result
        }

    def _determine_sentiment(self, analysis: str) -> str:
        """감정 분석"""
        lower = analysis.lower()
        if any(word in lower for word in ["긍정", "상승", "호재", "긍정적"]):
            return "positive"
        elif any(word in lower for word in ["부정", "하락", "악재", "부정적"]):
            return "negative"
        return "neutral"

    def _calculate_impact_score(self, analysis: str) -> int:
        """영향 점수 계산"""
        # 간단한 점수 계산 (실제로는 더 정교하게)
        score = 5  # 기본값
        
        # 키워드 기반 점수 조정
        lower = analysis.lower()
        if any(word in lower for word in ["큰 영향", "중요", "핵심", "주요"]):
            score += 2
        if any(word in lower for word in ["미미", "작은", "경미"]):
            score -= 2
        
        return max(1, min(10, score))

    def _parse_datetime(self, date_str: str) -> Optional[datetime]:
        try:
            return datetime.fromisoformat(date_str.replace("Z", "+00:00")).astimezone().replace(tzinfo=None)
        except ValueError:
            return None
