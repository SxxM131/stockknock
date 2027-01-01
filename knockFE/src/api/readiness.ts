import axios from 'axios';

const api = import.meta.env.VITE_API_BASE_URL || '/api';
const health = new URL('/health', new URL(api, window.location.origin)).href;
let pending: Promise<void> | undefined;

// Only poll during an active request. Do not replay signup or paid AI requests.
async function checkBackend() {
  const deadline = Date.now() + 240_000;
  while (Date.now() < deadline) {
    try {
      // No auth header or JSON content type: a sleeping server may reject OPTIONS.
      const response = await axios.get(health, { timeout: Math.min(15_000, deadline - Date.now()) });
      if (response.data?.status === 'ok') return;
    } catch (error) {
      if (!axios.isAxiosError(error)) throw error;
      const status = error.response?.status;
      if (status && status < 500 && status !== 429) throw error;
    }
    await new Promise(resolve => setTimeout(resolve, 4000));
  }
  throw new Error('서버 준비 시간이 초과됐습니다. 잠시 후 다시 시도해 주세요.');
}

export function waitForBackend() {
  return pending ??= checkBackend().finally(() => { pending = undefined; });
}
