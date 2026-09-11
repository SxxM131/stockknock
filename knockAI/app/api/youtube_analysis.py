from fastapi import APIRouter, HTTPException
from app.services.ai_service import AIService
from app.schemas import YoutubeAnalysisRequest, YoutubeAnalysisResponse

router = APIRouter(prefix="/api/ai", tags=["ai"])


@router.post("/analyze-youtube", response_model=YoutubeAnalysisResponse)
async def analyze_youtube(request: YoutubeAnalysisRequest):
    """유튜브 영상 AI 분석. 자막 원문 저장은 Spring에서 하지 않는다."""
    source_text = (request.source_text or "").strip()
    if not source_text:
        raise HTTPException(status_code=400, detail="영상 자막 또는 설명이 필요합니다.")

    ai_service = AIService()
    result = ai_service.analyze_youtube(
        request.channel_name or "",
        request.title or "",
        source_text,
    )
    return YoutubeAnalysisResponse(**result)
