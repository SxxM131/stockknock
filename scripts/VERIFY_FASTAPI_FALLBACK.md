# FastAPI 장애 시 GPT 폴백 검증 체크리스트

전체 절차, cause 표, 실기동 PASS/FAIL은 [docs/MANUAL_FALLBACK_TEST.md](../docs/MANUAL_FALLBACK_TEST.md)를 본다.

```bash
INTERNAL_TRIGGER_ENABLED=true ./scripts/verify-fastapi-fallback.sh
```

트리거 (플래그 on + Spring 재기동 후에만 존재):

```bash
curl -X POST "http://localhost:8080/api/internal/fallback-verify/market-briefing?forceRefresh=true"
curl -X POST "http://localhost:8080/api/internal/fallback-verify/youtube"
```

로컬 로그는 `scripts/.fallback-verify-logs/` (gitignore). 운영에서는 `INTERNAL_TRIGGER_ENABLED`를 켜지 않는다. prod 프로필은 트리거를 강제 `false`다.
