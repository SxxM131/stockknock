#!/usr/bin/env bash
# FastAPI(knockAI) 장애 시 Spring GPT 폴백 경로를 재현한다.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if [[ -S "${HOME}/.colima/docker.sock" && -z "${DOCKER_HOST:-}" ]]; then
  export DOCKER_HOST="unix://${HOME}/.colima/docker.sock"
fi

COMPOSE=(docker compose -p stockknockverifylocal -f docker-compose.yml -f docker-compose.verify.yml)
BE_URL="${BE_URL:-http://localhost:8080}"
AI_URL="${AI_URL:-http://localhost:8000}"
LOG_DIR="${LOG_DIR:-$ROOT/scripts/.fallback-verify-logs}"
mkdir -p "$LOG_DIR"
RESULT_FILE="$LOG_DIR/RESULTS.md"

red() { printf '\033[31m%s\033[0m\n' "$*"; }
green() { printf '\033[32m%s\033[0m\n' "$*"; }
yellow() { printf '\033[33m%s\033[0m\n' "$*"; }

need() {
  if ! command -v "$1" >/dev/null 2>&1; then
    red "필요 명령이 없습니다: $1"
    exit 1
  fi
}

wait_http() {
  local url="$1"
  local name="$2"
  local n=0
  until curl -sf "$url" >/dev/null 2>&1; do
    n=$((n + 1))
    if [[ "$n" -gt 90 ]]; then
      red "$name 대기 시간 초과: $url"
      "${COMPOSE[@]}" logs --tail 80 knockbe || true
      "${COMPOSE[@]}" logs --tail 40 knockai || true
      exit 1
    fi
    sleep 2
  done
  green "$name OK ($url)"
}

capture_logs() {
  local label="$1"
  "${COMPOSE[@]}" logs knockbe --since 3m >"$LOG_DIR/${label}.log" || true
}

assert_log() {
  local file="$1"
  local pattern="$2"
  local expect_present="$3"
  if grep -E "$pattern" "$file" >/dev/null 2>&1; then
    if [[ "$expect_present" == "yes" ]]; then
      green "  MATCH  $pattern"
    else
      red "  UNEXPECTED  $pattern"
      return 1
    fi
  else
    if [[ "$expect_present" == "yes" ]]; then
      red "  MISSING  $pattern"
      return 1
    else
      green "  ABSENT  $pattern"
    fi
  fi
}

json_field() {
  local file="$1"
  local key="$2"
  python3 - "$file" "$key" <<'PY'
import json, sys
path, key = sys.argv[1], sys.argv[2]
try:
    with open(path) as f:
        data = json.load(f)
except Exception:
    print("?")
    raise SystemExit(0)
val = data.get(key, "")
if isinstance(val, bool):
    print("true" if val else "false")
elif val is None:
    print("null")
else:
    print(val)
PY
}

need docker
need curl

: "${ADMIN_JWT:?Set ADMIN_JWT from the local verification administrator login}"
if [[ "${INTERNAL_TRIGGER_ENABLED:-}" != "true" ]]; then
  yellow "INTERNAL_TRIGGER_ENABLED=true 로 다시 실행하세요."
  yellow "예: INTERNAL_TRIGGER_ENABLED=true $0"
  exit 1
fi

PASS=0
FAIL=0
SKIP=0
ROW_DOWN_BRIEF="| knockai 다운 - 브리핑 | CONNECTION | (미실행) | FAIL |"
ROW_DOWN_YT="| knockai 다운 - 유튜브 | CONNECTION | (미실행) | FAIL |"
ROW_5XX="| knockai 5xx - 브리핑 | HTTP_SERVER | (미실행) | FAIL |"
ROW_OK="| knockai 정상 | (없음, SUCCESS) | (미실행) | FAIL |"

yellow "== 1) docker compose up (INTERNAL_TRIGGER_ENABLED=true) =="
INTERNAL_TRIGGER_ENABLED=true "${COMPOSE[@]}" up -d --build

wait_http "$BE_URL/api/news/recent?days=1" "knockbe"
if curl -sf "$AI_URL/health" >/dev/null 2>&1; then
  green "knockai OK ($AI_URL/health)"
  AI_UP=1
else
  yellow "knockai health 실패 — 생존 시나리오는 건너뛰고 다운 시나리오만 진행할 수 있습니다."
  AI_UP=0
  ROW_5XX="| knockai 5xx - 브리핑 | HTTP_SERVER | knockai health 실패로 미실행 | FAIL |"
  ROW_OK="| knockai 정상 | (없음, SUCCESS) | knockai health 실패로 미실행 | FAIL |"
fi

if [[ "$AI_UP" -eq 1 ]]; then
  yellow "== 2) 시나리오 A live: FastAPI 생존 시 시장 브리핑 =="
  curl -sS -H "Authorization: Bearer $ADMIN_JWT" -X POST "$BE_URL/api/internal/fallback-verify/market-briefing?forceRefresh=true" \
    | tee "$LOG_DIR/briefing-live.json"
  echo
  sleep 2
  capture_logs briefing-live
  cp "$LOG_DIR/briefing-live.log" "$LOG_DIR/briefing-http-server.log"
  LIVE_STATUS="$(json_field "$LOG_DIR/briefing-live.json" status)"

  if ! assert_log "$LOG_DIR/briefing-live.log" "FastAPI AI 호출 시도 uri=/api/ai/market-briefing" yes \
    || ! assert_log "$LOG_DIR/briefing-live.log" "cause=CONNECTION" no; then
    FAIL=$((FAIL + 1))
    ROW_5XX="| knockai 5xx - 브리핑 | HTTP_SERVER | live 로그 불일치 | FAIL |"
    ROW_OK="| knockai 정상 | (없음, SUCCESS) | live 로그 불일치 | FAIL |"
    yellow "live 브리핑 로그를 확인하세요: $LOG_DIR/briefing-live.log"
  elif grep -E "cause=HTTP_SERVER" "$LOG_DIR/briefing-live.log" >/dev/null 2>&1 \
    && grep -E "GPT 폴백 시도" "$LOG_DIR/briefing-live.log" >/dev/null 2>&1; then
    PASS=$((PASS + 1))
    SKIP=$((SKIP + 1))
    ROW_5XX="| knockai 5xx - 브리핑 | HTTP_SERVER | cause=HTTP_SERVER, GPT 폴백 시도, DB status=${LIVE_STATUS} | PASS |"
    ROW_OK="| knockai 정상 | (없음, SUCCESS) | 더미 OPENAI_API_KEY 로 FastAPI가 5xx — 정상 키 케이스는 이번 실행에서 N/A | SKIP |"
    green "knockai 5xx 폴백 경로 확인 (더미 키)"
  elif grep -E "FastAPI AI 호출 성공|FastAPI 응답 수신" "$LOG_DIR/briefing-live.log" >/dev/null 2>&1 \
    && ! grep -E "GPT 폴백 시도" "$LOG_DIR/briefing-live.log" >/dev/null 2>&1; then
    PASS=$((PASS + 1))
    SKIP=$((SKIP + 1))
    ROW_OK="| knockai 정상 | (없음, SUCCESS) | FastAPI 성공, DB status=${LIVE_STATUS} | PASS |"
    ROW_5XX="| knockai 5xx - 브리핑 | HTTP_SERVER | 유효 키라 5xx 미유발 — 다운/연결 실패로 대체 확인 | SKIP |"
    green "FastAPI 성공 경로 (GPT 폴백 없음)"
  else
    FAIL=$((FAIL + 1))
    ROW_5XX="| knockai 5xx - 브리핑 | HTTP_SERVER | 예상 로그 없음, status=${LIVE_STATUS} | FAIL |"
    ROW_OK="| knockai 정상 | (없음, SUCCESS) | 성공/5xx 어느 쪽도 명확하지 않음 | FAIL |"
    yellow "live 브리핑 로그를 확인하세요: $LOG_DIR/briefing-live.log"
  fi
fi

yellow "== 3) knockai 정지 =="
"${COMPOSE[@]}" stop knockai

yellow "== 4) 시나리오 A down: FastAPI 다운 시 시장 브리핑 폴백 =="
curl -sS -H "Authorization: Bearer $ADMIN_JWT" -X POST "$BE_URL/api/internal/fallback-verify/market-briefing?forceRefresh=true" \
  | tee "$LOG_DIR/briefing-down.json"
echo
sleep 2
capture_logs briefing-down
DOWN_STATUS="$(json_field "$LOG_DIR/briefing-down.json" status)"
if assert_log "$LOG_DIR/briefing-down.log" "FastAPI AI 호출 시도 uri=/api/ai/market-briefing" yes \
  && assert_log "$LOG_DIR/briefing-down.log" "cause=CONNECTION" yes \
  && assert_log "$LOG_DIR/briefing-down.log" "GPT 폴백 시도" yes; then
  PASS=$((PASS + 1))
  ROW_DOWN_BRIEF="| knockai 다운 - 브리핑 | CONNECTION | cause=CONNECTION, GPT 폴백 시도, DB status=${DOWN_STATUS} | PASS |"
  green "시장 브리핑 폴백 경로 확인"
else
  FAIL=$((FAIL + 1))
  ROW_DOWN_BRIEF="| knockai 다운 - 브리핑 | CONNECTION | 로그 불일치, DB status=${DOWN_STATUS} | FAIL |"
  yellow "down 브리핑 로그: $LOG_DIR/briefing-down.log"
fi

yellow "== 5) 시나리오 B down: 유튜브 분석 폴백 =="
curl -sS -H "Authorization: Bearer $ADMIN_JWT" -X POST "$BE_URL/api/internal/fallback-verify/youtube" \
  | tee "$LOG_DIR/youtube-down.json"
echo
sleep 2
capture_logs youtube-down
YT_STATUS="$(json_field "$LOG_DIR/youtube-down.json" analysisStatus)"
YT_TRANSCRIPT="$(json_field "$LOG_DIR/youtube-down.json" transcriptStored)"
if assert_log "$LOG_DIR/youtube-down.log" "FastAPI AI 호출 시도 uri=/api/ai/analyze-youtube" yes \
  && assert_log "$LOG_DIR/youtube-down.log" "cause=CONNECTION" yes \
  && assert_log "$LOG_DIR/youtube-down.log" "GPT 폴백 시도" yes \
  && grep -q '"transcriptStored":false' "$LOG_DIR/youtube-down.json"; then
  PASS=$((PASS + 1))
  ROW_DOWN_YT="| knockai 다운 - 유튜브 | CONNECTION | cause 폴백 + transcriptStored=${YT_TRANSCRIPT}, analysisStatus=${YT_STATUS} | PASS |"
  green "유튜브 분석 폴백 경로 확인 (자막 미저장)"
else
  FAIL=$((FAIL + 1))
  ROW_DOWN_YT="| knockai 다운 - 유튜브 | CONNECTION | 로그/응답 불일치, transcriptStored=${YT_TRANSCRIPT} | FAIL |"
  yellow "youtube 로그/응답: $LOG_DIR/youtube-down.log $LOG_DIR/youtube-down.json"
fi

yellow "== 6) knockai 재기동 =="
"${COMPOSE[@]}" start knockai || true

yellow "== 7) 트리거 비활성으로 knockbe 재기동 =="
INTERNAL_TRIGGER_ENABLED=false "${COMPOSE[@]}" up -d knockbe

{
  echo "# FastAPI 폴백 실기동 결과"
  echo
  echo "실행 시각: $(date '+%Y-%m-%d %H:%M %Z')"
  echo
  echo "| 케이스 | 기대 cause | 실제 결과 | PASS/FAIL |"
  echo "|---|---|---|---|"
  echo "$ROW_DOWN_BRIEF"
  echo "$ROW_DOWN_YT"
  echo "$ROW_5XX"
  echo "$ROW_OK"
  echo
  echo "집계: PASS=$PASS FAIL=$FAIL SKIP=$SKIP"
} | tee "$RESULT_FILE"

echo
echo "로그 디렉터리: $LOG_DIR"
echo "상세 체크리스트: docs/MANUAL_FALLBACK_TEST.md"

if [[ "$FAIL" -gt 0 ]]; then
  exit 1
fi
