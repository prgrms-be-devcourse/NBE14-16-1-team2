import assert from 'node:assert/strict'
import { test } from 'node:test'
import { compute_reconnect_delay, reconnectMaxDelayMs } from './reconnectDelay.js'
import { create_recent_id_set } from './recentIdSet.js'

test('같은 이벤트 ID 는 한 번만 통과한다', () => {
  const recentIds = create_recent_id_set(10)
  assert.equal(recentIds.add('e1'), true)
  assert.equal(recentIds.add('e1'), false)
  assert.equal(recentIds.add('e2'), true)
})

test('기억하는 ID 수는 상한을 넘지 않고 오래된 것부터 잊는다', () => {
  const recentIds = create_recent_id_set(3)
  for (const id of ['a', 'b', 'c', 'd']) {
    recentIds.add(id)
  }
  assert.equal(recentIds.size(), 3)
  assert.equal(recentIds.add('a'), true) // 가장 오래된 a 는 잊었다
  assert.equal(recentIds.add('d'), false)
})

test('ID 가 없는 이벤트는 중복 판단 없이 표시한다', () => {
  const recentIds = create_recent_id_set(3)
  assert.equal(recentIds.add(undefined), true)
  assert.equal(recentIds.add(''), true)
  assert.equal(recentIds.size(), 0)
})

test('재접속 대기는 지수적으로 늘고 상한을 넘지 않는다', () => {
  assert.equal(compute_reconnect_delay(0, 0), 500)
  assert.equal(compute_reconnect_delay(0, 1), 1000)
  assert.equal(compute_reconnect_delay(1, 1), 2000)
  assert.equal(compute_reconnect_delay(3, 1), 8000)
  for (let attempt = 0; attempt < 50; attempt += 1) {
    const delay = compute_reconnect_delay(attempt, Math.random())
    assert.ok(delay > 0 && delay <= reconnectMaxDelayMs)
  }
  assert.equal(compute_reconnect_delay(100, 1), reconnectMaxDelayMs)
  assert.equal(compute_reconnect_delay(100, 0), reconnectMaxDelayMs / 2)
})
