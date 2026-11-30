export const reconnectBaseDelayMs = 1000
export const reconnectMaxDelayMs = 30000

/**
 * 재접속 대기 시간 (지수 백오프, 상한 있음)
 * attempt 0 → 0.5~1초, 1 → 1~2초, 2 → 2~4초 … 최대 15~30초.
 * 무작위 값(0~1)으로 절반 범위를 흔들어 여러 관리자가 동시에 재접속하지 않게 한다.
 */
export function compute_reconnect_delay(attempt, randomValue = Math.random()) {
  const exponent = Math.min(Math.max(attempt, 0), 10)
  const cappedDelay = Math.min(reconnectMaxDelayMs, reconnectBaseDelayMs * 2 ** exponent)
  const clampedRandom = Math.min(Math.max(randomValue, 0), 1)
  return Math.round(cappedDelay / 2 + (cappedDelay / 2) * clampedRandom)
}
