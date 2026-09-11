from fastapi import APIRouter, HTTPException
from app.services.ai_service import AIService
from app.schemas import MarketBriefingRequest, MarketBriefingResponse

router = APIRouter(prefix="/api/ai", tags=["ai"])


@router.post("/market-briefing", response_model=MarketBriefingResponse)
async def generate_market_briefing(request: MarketBriefingRequest):
    """오늘의 시장 브리핑 생성. 캐시/저장은 Spring이 담당한다."""
    briefing_date = (request.date or "").strip()
    if not briefing_date:
        raise HTTPException(status_code=400, detail="브리핑 날짜가 필요합니다.")

    ai_service = AIService()
    briefing = ai_service.generate_market_briefing(
        briefing_date,
        request.market_summary,
    )
    return MarketBriefingResponse(briefing=briefing)
