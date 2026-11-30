import assert from 'node:assert/strict'
import { test } from 'node:test'
import { start_admin_notification_stream } from './adminNotificationStream.js'

const encoder = new TextEncoder()

/** 테스트용 스트리밍 응답: push(text)로 청크를 보내고 end()·fail()로 끝낸다. abort 신호도 따른다. */
function create_stream_response(signal, status = 200) {
  let controller
  const body = new ReadableStream({
    start(streamController) {
      controller = streamController
    },
  })
  signal?.addEventListener('abort', () => {
    try {
      controller.error(new DOMException('aborted', 'AbortError'))
    } catch {
      // 이미 닫힘
    }
  })
  return {
    response: { status, ok: status >= 200 && status < 300, body },
    push: (text) => controller.enqueue(encoder.encode(text)),
    end: () => controller.close(),
  }
}

/** 수동 타이머: 실제로 기다리지 않고 run_next()로 하나씩 실행 */
function create_manual_timers() {
  const timers = new Map()
  let nextId = 1
  return {
    setTimer: (callback, delay) => {
      const id = nextId
      nextId += 1
      timers.set(id, { callback, delay })
      return id
    },
    clearTimer: (id) => timers.delete(id),
    pending: () => [...timers.values()],
    run_reconnect: () => {
      // 재접속 타이머(watchdog 아님)를 찾아 실행
      const entry = [...timers.entries()].find(([, timer]) => timer.delay < 40000)
      if (entry) {
        timers.delete(entry[0])
        entry[1].callback()
      }
      return Boolean(entry)
    },
  }
}

const flush = () => new Promise((resolve) => setTimeout(resolve, 0))

test('최초 응답이 없으면 15초 후 중단하고 재접속하며 stop 시 타이머를 정리한다', async () => {
  const timers = create_manual_timers()
  let calls = 0
  const stream = start_admin_notification_stream({
    url: 'https://example.invalid/stream',
    getToken: () => 'test-token',
    onOrderAccepted: () => {},
    onUnauthorized: () => assert.fail('연결 지연은 인증 실패가 아니다'),
    fetchImpl: (_url, { signal }) => {
      calls += 1
      return new Promise((_resolve, reject) => {
        signal.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')), { once: true })
      })
    },
    setTimer: timers.setTimer,
    clearTimer: timers.clearTimer,
    randomValue: () => 0,
  })
  assert.equal(timers.pending()[0].delay, 15000)
  assert.ok(timers.run_reconnect()) // 최초 연결 제한 시간 경과
  await flush()
  assert.equal(timers.pending().length, 1)
  assert.ok(timers.run_reconnect()) // 백오프 후 재접속
  assert.equal(calls, 2)
  stream.stop()
  await flush()
  assert.equal(timers.pending().length, 0)
})

function setup({ token = 'token-1', responses }) {
  const calls = []
  const events = []
  const unauthorized = []
  const states = []
  let reconnectedCount = 0
  const timers = create_manual_timers()
  const streams = []
  const stream = start_admin_notification_stream({
    url: 'http://localhost:8080/api/admin/notifications/stream',
    getToken: () => token,
    onOrderAccepted: (data) => events.push(data),
    onUnauthorized: (usedToken) => unauthorized.push(usedToken),
    onStateChange: (state) => states.push(state),
    onReconnected: () => {
      reconnectedCount += 1
    },
    fetchImpl: async (url, init) => {
      calls.push({ url, init })
      const next = responses.shift()
      if (next === 'network-error') {
        throw new TypeError('Failed to fetch')
      }
      const created = create_stream_response(init.signal, next ?? 200)
      streams.push(created)
      return created.response
    },
    setTimer: timers.setTimer,
    clearTimer: timers.clearTimer,
    randomValue: () => 0,
  })
  return { stream, calls, events, unauthorized, states, timers, streams, reconnected: () => reconnectedCount }
}

test('Authorization 헤더로만 토큰을 보내고 URL 에는 넣지 않는다', async () => {
  const context = setup({ responses: [200] })
  await flush()
  assert.equal(context.calls.length, 1)
  assert.equal(context.calls[0].init.headers.Authorization, 'Bearer token-1')
  assert.ok(!context.calls[0].url.includes('token'))
  context.stream.stop()
})

test('분할 청크로 온 주문 이벤트를 전달하고 heartbeat 는 무시한다', async () => {
  const context = setup({ responses: [200] })
  await flush()
  const [serverStream] = context.streams
  serverStream.push('event:ready\ndata:{"heartbeatIntervalSeconds":15}\n\nevent:heart')
  serverStream.push('beat\ndata:{}\n\nid:e1\nevent:order-accepted\ndata:{"eventId":"e1",')
  serverStream.push('"orderId":3,"merged":false}\n\n')
  await flush()
  assert.deepEqual(context.events, [{ eventId: 'e1', orderId: 3, merged: false }])
  assert.ok(context.states.includes('connected'))
  context.stream.stop()
})

test('401 응답이면 재접속하지 않고 사용한 토큰으로 인증 실패를 알린다', async () => {
  const context = setup({ responses: [401] })
  await flush()
  assert.deepEqual(context.unauthorized, ['token-1'])
  assert.equal(context.timers.run_reconnect(), false)
  assert.equal(context.calls.length, 1)
})

test('auth-expired 이벤트를 받으면 연결을 끝내고 다시 연결하지 않는다', async () => {
  const context = setup({ responses: [200] })
  await flush()
  context.streams[0].push('event:ready\ndata:{}\n\nevent:auth-expired\ndata:{"code":"UNAUTHORIZED"}\n\n')
  await flush()
  assert.deepEqual(context.unauthorized, ['token-1'])
  assert.equal(context.timers.run_reconnect(), false)
  assert.equal(context.calls.length, 1)
})

test('연결이 끊기면 백오프로 다시 연결하고, 다시 연결되면 놓친 알림 안내를 한다', async () => {
  const context = setup({ responses: [200, 'network-error', 503, 200] })
  await flush()
  context.streams[0].push('event:ready\ndata:{}\n\n')
  await flush()
  context.streams[0].end() // 서버가 연결을 닫음
  await flush()

  assert.ok(context.timers.run_reconnect()) // 1차: 네트워크 오류
  await flush()
  assert.ok(context.timers.run_reconnect()) // 2차: 503
  await flush()
  const delays = context.timers.pending().map((timer) => timer.delay)
  assert.ok(delays.some((delay) => delay >= 2000), '시도할수록 대기 시간이 늘어난다')
  assert.ok(context.timers.run_reconnect()) // 3차: 성공
  await flush()
  context.streams.at(-1).push('event:ready\ndata:{}\n\n') // 마지막(성공한) 연결
  await flush()

  assert.equal(context.calls.length, 4)
  assert.equal(context.reconnected(), 1)
  context.stream.stop()
})

test('stop() 후에는 진행 중인 연결을 끊고 다시 연결하지 않는다 (로그아웃·화면 해제·StrictMode)', async () => {
  const context = setup({ responses: [200, 200] })
  context.stream.stop() // fetch 응답 전에 중단 (StrictMode 첫 effect 정리와 같은 상황)
  await flush()
  await flush()
  assert.equal(context.timers.run_reconnect(), false)
  assert.equal(context.calls.length, 1)
  assert.ok(context.states.includes('stopped'))
  assert.deepEqual(context.unauthorized, [])
})

test('토큰이 없으면 연결하지 않고 인증 실패로 처리한다', async () => {
  const context = setup({ token: null, responses: [] })
  await flush()
  assert.equal(context.calls.length, 0)
  assert.deepEqual(context.unauthorized, [null])
})

test('heartbeat 가 오래 오지 않으면 연결을 끊고 다시 연결한다', async () => {
  const context = setup({ responses: [200, 200] })
  await flush()
  context.streams[0].push('event:ready\ndata:{"heartbeatIntervalSeconds":15}\n\n')
  await flush()
  const watchdog = context.timers.pending().find((timer) => timer.delay === 45000)
  assert.ok(watchdog, 'heartbeat 15초의 3배(45초) 감시 타이머')
  watchdog.callback() // 45초 동안 아무것도 안 온 상황
  await flush()
  await flush()
  assert.ok(context.timers.run_reconnect())
  await flush()
  assert.equal(context.calls.length, 2)
  context.stream.stop()
})

test('잘못된 JSON 데이터는 무시한다', async () => {
  const context = setup({ responses: [200] })
  await flush()
  context.streams[0].push('event:order-accepted\ndata:{broken\n\nevent:order-accepted\ndata:{"eventId":"ok"}\n\n')
  await flush()
  assert.deepEqual(context.events, [{ eventId: 'ok' }])
  context.stream.stop()
})
