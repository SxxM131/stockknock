import os
import unittest
from unittest.mock import MagicMock, patch

os.environ["DATABASE_URL"] = "sqlite:///:memory:"
os.environ["OPENAI_API_KEY"] = ""
os.environ["SUPABASE"] = "0"

from fastapi import FastAPI
from fastapi.responses import JSONResponse
from fastapi.testclient import TestClient

from app.api.ai import router
from app.api.market_briefing import router as market_briefing_router
from app.api.youtube_analysis import router as youtube_analysis_router
from app.database import get_db
from app.exceptions import AIProviderError


def _mock_db():
    db = MagicMock()
    execute_result = MagicMock()
    execute_result.scalars.return_value.all.return_value = []
    execute_result.scalar_one_or_none.return_value = None
    db.execute.return_value = execute_result
    yield db


class AIApiTestCase(unittest.TestCase):
    def setUp(self):
        self.app = FastAPI()
        self.app.include_router(router)
        self.app.include_router(market_briefing_router)
        self.app.include_router(youtube_analysis_router)
        self.app.dependency_overrides[get_db] = _mock_db
        self.app.add_exception_handler(AIProviderError, self._handle_ai_error)
        self.client = TestClient(self.app)

    @staticmethod
    async def _handle_ai_error(request, exc: AIProviderError):
        return JSONResponse(
            status_code=exc.status_code,
            content={"detail": exc.public_message},
        )

    def tearDown(self):
        self.app.dependency_overrides.clear()

    def test_chat_rejects_empty_question(self):
        response = self.client.post(
            "/api/ai/chat",
            json={"question": "", "user_id": 1},
        )
        self.assertEqual(response.status_code, 422)

    def test_chat_rejects_whitespace_question(self):
        response = self.client.post(
            "/api/ai/chat",
            json={"question": "   ", "user_id": 1},
        )
        self.assertEqual(response.status_code, 400)

    def test_chat_success_returns_ai_response(self):
        mock_service = MagicMock()
        mock_service.answer_question_with_context.return_value = "현재 기준으로 보면 분석 결과입니다."

        with patch("app.api.ai.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/chat",
                json={
                    "question": "삼성전자 전망은?",
                    "user_id": 1,
                    "conversation_history": "",
                },
            )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["response"], "현재 기준으로 보면 분석 결과입니다.")
        mock_service.answer_question_with_context.assert_called_once()

    def test_chat_rate_limit_does_not_leak_internal_error(self):
        mock_service = MagicMock()
        mock_service.answer_question_with_context.side_effect = AIProviderError(
            "AI 요청이 많아 잠시 후 다시 시도해주세요.",
            status_code=429,
        )

        with patch("app.api.ai.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/chat",
                json={"question": "반도체 이슈 요약", "user_id": 1},
            )

        self.assertEqual(response.status_code, 429)
        body = response.json()["detail"]
        self.assertNotIn("OPENAI", body)
        self.assertNotIn("api_key", body.lower())
        self.assertIn("잠시 후", body)

    def test_chat_timeout_returns_504(self):
        mock_service = MagicMock()
        mock_service.answer_question_with_context.side_effect = AIProviderError(
            "AI 응답 시간이 초과되었습니다.",
            status_code=504,
        )

        with patch("app.api.ai.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/chat",
                json={"question": "애플 주식 전망은?", "user_id": 1},
            )

        self.assertEqual(response.status_code, 504)

    def test_analyze_portfolio_requires_summary(self):
        response = self.client.post(
            "/api/ai/analyze-portfolio",
            json={"portfolio_summary": ""},
        )
        self.assertEqual(response.status_code, 422)

    def test_analyze_portfolio_success(self):
        mock_service = MagicMock()
        mock_service.analyze_portfolio.return_value = "포트폴리오 분석 결과"

        with patch("app.api.ai.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/analyze-portfolio",
                json={"portfolio_summary": "- 삼성전자 10주"},
            )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["analysis"], "포트폴리오 분석 결과")


class MarketBriefingApiTestCase(unittest.TestCase):
    def setUp(self):
        self.app = FastAPI()
        self.app.include_router(market_briefing_router)
        self.app.add_exception_handler(AIProviderError, self._handle_ai_error)
        self.client = TestClient(self.app)

    @staticmethod
    async def _handle_ai_error(request, exc: AIProviderError):
        return JSONResponse(
            status_code=exc.status_code,
            content={"detail": exc.public_message},
        )

    def test_rejects_empty_date(self):
        response = self.client.post("/api/ai/market-briefing", json={"date": ""})
        self.assertEqual(response.status_code, 422)

    def test_rejects_whitespace_date(self):
        response = self.client.post("/api/ai/market-briefing", json={"date": "   "})
        self.assertEqual(response.status_code, 400)

    def test_success_returns_briefing(self):
        mock_service = MagicMock()
        mock_service.generate_market_briefing.return_value = "코스피는 강보합으로 출발했다."

        with patch("app.api.market_briefing.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/market-briefing",
                json={"date": "2026-09-10", "market_summary": "코스피 0.4%"},
            )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["briefing"], "코스피는 강보합으로 출발했다.")
        mock_service.generate_market_briefing.assert_called_once()

    def test_rate_limit_does_not_leak_internal_error(self):
        mock_service = MagicMock()
        mock_service.generate_market_briefing.side_effect = AIProviderError(
            "AI 요청이 많아 잠시 후 다시 시도해주세요.",
            status_code=429,
        )

        with patch("app.api.market_briefing.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/market-briefing",
                json={"date": "2026-09-10"},
            )

        self.assertEqual(response.status_code, 429)
        body = response.json()["detail"]
        self.assertNotIn("OPENAI", body)
        self.assertNotIn("api_key", body.lower())

    def test_timeout_returns_504(self):
        mock_service = MagicMock()
        mock_service.generate_market_briefing.side_effect = AIProviderError(
            "AI 응답 시간이 초과되었습니다.",
            status_code=504,
        )

        with patch("app.api.market_briefing.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/market-briefing",
                json={"date": "2026-09-10"},
            )

        self.assertEqual(response.status_code, 504)


class YoutubeAnalysisApiTestCase(unittest.TestCase):
    def setUp(self):
        self.app = FastAPI()
        self.app.include_router(youtube_analysis_router)
        self.app.add_exception_handler(AIProviderError, self._handle_ai_error)
        self.client = TestClient(self.app)

    @staticmethod
    async def _handle_ai_error(request, exc: AIProviderError):
        return JSONResponse(
            status_code=exc.status_code,
            content={"detail": exc.public_message},
        )

    def test_rejects_empty_source_text(self):
        response = self.client.post(
            "/api/ai/analyze-youtube",
            json={"source_text": "", "title": "영상"},
        )
        self.assertEqual(response.status_code, 422)

    def test_rejects_whitespace_source_text(self):
        response = self.client.post(
            "/api/ai/analyze-youtube",
            json={"source_text": "   ", "title": "영상"},
        )
        self.assertEqual(response.status_code, 400)

    def test_success_returns_structured_analysis(self):
        mock_service = MagicMock()
        mock_service.analyze_youtube.return_value = {
            "summary": "반도체 업황 회복을 기대한다.",
            "key_stocks": ["005930", "000660"],
            "forecast_period": "중기",
            "sentiment": "positive",
            "ai_comment": "수급과 실적 개선을 함께 봐야 한다.",
        }

        with patch("app.api.youtube_analysis.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/analyze-youtube",
                json={
                    "channel_name": "채널",
                    "title": "이번 주 전망",
                    "source_text": "삼성전자와 하이닉스 이야기를 합니다.",
                },
            )

        self.assertEqual(response.status_code, 200)
        body = response.json()
        self.assertEqual(body["summary"], "반도체 업황 회복을 기대한다.")
        self.assertEqual(body["key_stocks"], ["005930", "000660"])
        self.assertEqual(body["forecast_period"], "중기")
        self.assertEqual(body["sentiment"], "positive")
        self.assertNotIn("OPENAI", str(body))

    def test_rate_limit_does_not_leak_internal_error(self):
        mock_service = MagicMock()
        mock_service.analyze_youtube.side_effect = AIProviderError(
            "AI 요청이 많아 잠시 후 다시 시도해주세요.",
            status_code=429,
        )

        with patch("app.api.youtube_analysis.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/analyze-youtube",
                json={"source_text": "자막 본문", "title": "영상"},
            )

        self.assertEqual(response.status_code, 429)
        body = response.json()["detail"]
        self.assertNotIn("sk-", body)
        self.assertNotIn("api_key", body.lower())

    def test_timeout_returns_504(self):
        mock_service = MagicMock()
        mock_service.analyze_youtube.side_effect = AIProviderError(
            "AI 응답 시간이 초과되었습니다.",
            status_code=504,
        )

        with patch("app.api.youtube_analysis.AIService", return_value=mock_service):
            response = self.client.post(
                "/api/ai/analyze-youtube",
                json={"source_text": "자막 본문"},
            )

        self.assertEqual(response.status_code, 504)


class AIServiceErrorMappingTestCase(unittest.TestCase):
    def test_missing_api_key_raises_503(self):
        from app.services.ai_service import AIService

        with patch.dict(os.environ, {"OPENAI_API_KEY": ""}, clear=False):
            service = AIService()
            service.client = None
            with self.assertRaises(AIProviderError) as ctx:
                service.analyze_news("뉴스 본문")
            self.assertEqual(ctx.exception.status_code, 503)
            self.assertNotIn("OPENAI", ctx.exception.public_message)

    def test_openai_exception_is_sanitized(self):
        from app.services.ai_service import AIService

        service = AIService()
        service.client = MagicMock()
        service.client.chat.completions.create.side_effect = RuntimeError(
            "Incorrect API key provided: sk-secret"
        )

        with self.assertRaises(AIProviderError) as ctx:
            service.analyze_news("뉴스 본문")

        self.assertEqual(ctx.exception.status_code, 502)
        self.assertNotIn("sk-secret", ctx.exception.public_message)
        self.assertNotIn("API key", ctx.exception.public_message)


if __name__ == "__main__":
    unittest.main()
