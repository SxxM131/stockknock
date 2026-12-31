-- 기존 Supabase 스키마용 수동 업데이트. 기존 브리핑은 본문이 있는 성공 건이다.
BEGIN;
ALTER TABLE public.stock_price_history
    ADD COLUMN IF NOT EXISTS previous_close NUMERIC(18,4);
ALTER TABLE public.market_briefing
    ADD COLUMN IF NOT EXISTS status VARCHAR(255) NOT NULL DEFAULT 'SUCCESS',
    ALTER COLUMN content DROP NOT NULL;
COMMIT;
