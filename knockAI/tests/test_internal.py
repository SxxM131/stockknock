import os
import unittest
from unittest.mock import patch
from fastapi.testclient import TestClient


class InternalAccessTests(unittest.TestCase):
    def test_only_health_is_public(self):
        token = "test-" * 8
        with patch.dict(os.environ, DATABASE_URL="sqlite:///:memory:", INTERNAL_API_TOKEN=token):
            from app.main import app
            with TestClient(app) as client:
                self.assertEqual(client.get("/health").status_code, 200)
                self.assertEqual(client.get("/openapi.json").status_code, 401)
                self.assertEqual(client.get("/openapi.json", headers={"X-Internal-Token": token}).status_code, 200)


class NewsImportTests(unittest.IsolatedAsyncioTestCase):
    async def test_import_deduplicates_and_links_symbols(self):
        from datetime import datetime, timezone
        from unittest.mock import AsyncMock, MagicMock
        import httpx
        from app.models import NewsStockRelation, Stock
        from app.services.news_service import NewsService
        db = MagicMock()
        db.execute.return_value.scalars.return_value.all.return_value = [Stock(symbol="005930", name="삼성전자")]
        db.execute.return_value.first.side_effect = [None, (1,)]
        article = {"title": "삼성전자 소식", "url": "https://example.org/story",
                   "publishedAt": datetime.now(timezone.utc).isoformat()}
        response = httpx.Response(200, json={"articles": [article, article]},
                                  request=httpx.Request("GET", "https://example.org"))
        with patch.dict(os.environ, NEWS_API_KEY="fixture", OPENAI_API_KEY=""), \
                patch.object(httpx.AsyncClient, "get", new=AsyncMock(return_value=response)):
            await NewsService(db).collect_general_stock_news()
        self.assertEqual(db.add.call_count, 2)
        relation = db.add.call_args.args[0]
        self.assertIsInstance(relation, NewsStockRelation)
        self.assertEqual(relation.stock_symbol, "005930")
        db.commit.assert_called_once()
