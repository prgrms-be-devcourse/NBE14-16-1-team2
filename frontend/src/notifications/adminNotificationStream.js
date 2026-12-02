/*
 * 관리자 실시간 주문 알림 스트림 (fetch 스트리밍 + SSE 파서)
 * - 토큰은 Authorization 헤더로만 보낸다. URL 쿼리에 넣지 않는다. (EventSource는 헤더를 못 보내 사용하지 않음)
 * - 연결이 끊기거나 오류가 나면 제한된 지수 백오프로 다시 연결한다.
 * - 401 응답 또는 auth-expired 이벤트를 받으면 재접속하지 않고 onUnauthorized(사용한 토큰)를 부른다.
 * - heartbeat가 일정 시간 오지 않으면 연결이 멈춘 것으로 보고 끊은 뒤 다시 연결한다.
 * - stop() 후에는 진행 중인 요청을 중단하고 어떤 재접속도 하지 않는다.
 * - 재접속해도 끊긴 동안의 주문 알림은 다시 오지 않는다. (서버가 보관하지 않음) 최종 확인은 주문 목록으로 한다.
 * - 토큰·헤더 값을 로그에 남기지 않는다.
 *
 * 이 파일은 React·Vite에 의존하지 않아 node --test로 테스트한다. (fetch·타이머·난수는 주입 가능)
 */
import { compute_reconnect_delay } from './reconnectDelay.js'
import { create_sse_parser } from './sseParser.js'

export const defaultHeartbeatTimeoutMs = 45000
export const defaultConnectTimeoutMs = 15000

/**
 * 스트림을 시작한다. 돌려받은 stop()으로 끝낸다.
 * options
 *  - url: 스트림 주소 (전체 URL)
 *  - getToken(): 현재 관리자 토큰 (없으면 null)
 *  - onOrderAccepted(data): order-accepted 이벤트 데이터
 *  - onUnauthorized(usedToken): 401·토큰 만료
 *  - onStateChange(state): 'connecting' | 'connected' | 'reconnecting' | 'stopped'
 *  - onReconnected(): 끊겼다가 다시 연결됐을 때 (놓친 알림 안내용)
 */
export function start_admin_notification_stream({
  url,
  getToken,
  onOrderAccepted,
  onUnauthorized,
  onStateChange = () => {},
  onReconnected = () => {},
  fetchImpl = (...args) => globalThis.fetch(...args),
  setTimer = (...args) => globalThis.setTimeout(...args),
  clearTimer = (...args) => globalThis.clearTimeout(...args),
  randomValue = () => Math.random(),
}) {
  let isStopped = false
  let abortController = null
  let reconnectTimer = null
  let watchdogTimer = null
  let connectTimer = null
  let reconnectAttempt = 0
  let hasConnectedBefore = false
  let heartbeatTimeoutMs = defaultHeartbeatTimeoutMs

  function stop() {
    if (isStopped) {
      return
    }
    isStopped = true
    clearTimer(reconnectTimer)
    clearTimer(watchdogTimer)
    clearTimer(connectTimer)
    abortController?.abort()
    onStateChange('stopped')
  }

  function stop_as_unauthorized(usedToken) {
    stop()
    onUnauthorized(usedToken)
  }

  function schedule_reconnect() {
    if (isStopped) {
      return
    }
    clearTimer(watchdogTimer)
    onStateChange('reconnecting')
    const delay = compute_reconnect_delay(reconnectAttempt, randomValue())
    reconnectAttempt += 1
    reconnectTimer = setTimer(connect, delay)
  }

  function reset_watchdog(controller) {
    clearTimer(watchdogTimer)
    watchdogTimer = setTimer(() => controller.abort(), heartbeatTimeoutMs)
  }

  function handle_event(sseEvent, usedToken) {
    if (sseEvent.event === 'ready') {
      reconnectAttempt = 0
      const intervalSeconds = Number(parse_json(sseEvent.data)?.heartbeatIntervalSeconds)
      if (Number.isFinite(intervalSeconds) && intervalSeconds > 0) {
        heartbeatTimeoutMs = Math.max(intervalSeconds * 3 * 1000, 10000)
      }
      onStateChange('connected')
      if (hasConnectedBefore) {
        onReconnected()
      }
      hasConnectedBefore = true
      return
    }
    if (sseEvent.event === 'auth-expired') {
      stop_as_unauthorized(usedToken)
      return
    }
    if (sseEvent.event === 'order-accepted') {
      const data = parse_json(sseEvent.data)
      if (data && typeof data === 'object') {
        onOrderAccepted(data)
      }
    }
    // heartbeat: 수신 자체로 watchdog이 연장된다
  }

  async function connect() {
    if (isStopped) {
      return
    }
    const usedToken = getToken()
    if (!usedToken) {
      stop_as_unauthorized(null)
      return
    }

    const controller = new AbortController()
    abortController = controller
    onStateChange('connecting')

    let response
    connectTimer = setTimer(() => controller.abort(), defaultConnectTimeoutMs)
    try {
      response = await fetchImpl(url, {
        method: 'GET',
        headers: { Accept: 'text/event-stream, application/json', Authorization: `Bearer ${usedToken}` },
        cache: 'no-store',
        signal: controller.signal,
      })
    } catch {
      schedule_reconnect()
      return
    } finally {
      clearTimer(connectTimer)
    }
    if (isStopped) {
      controller.abort()
      return
    }
    if (response.status === 401) {
      stop_as_unauthorized(usedToken)
      return
    }
    if (!response.ok || !response.body) {
      schedule_reconnect()
      return
    }

    const reader = response.body.getReader()
    const decoder = new TextDecoder()
    const parser = create_sse_parser()
    reset_watchdog(controller)
    try {
      while (!isStopped) {
        const { done, value } = await reader.read()
        if (done) {
          break
        }
        reset_watchdog(controller)
        for (const sseEvent of parser.push(decoder.decode(value, { stream: true }))) {
          handle_event(sseEvent, usedToken)
          if (isStopped) {
            break
          }
        }
      }
    } catch {
      // 네트워크 끊김·watchdog 중단·stop()의 abort
    } finally {
      clearTimer(watchdogTimer)
    }
    if (isStopped) {
      try {
        await reader.cancel()
      } catch {
        // 이미 닫힘
      }
      return
    }
    schedule_reconnect()
  }

  connect()
  return { stop }
}

function parse_json(text) {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}
