// 실행: npm.cmd run test (Node 내장 테스트 러너, 추가 설치 없음)
import assert from 'node:assert/strict'
import { test } from 'node:test'
import { create_sse_parser } from './sseParser.js'

function push_all(chunks) {
  const parser = create_sse_parser()
  return chunks.flatMap((chunk) => parser.push(chunk))
}

test('한 청크에 여러 이벤트가 들어와도 모두 읽는다', () => {
  const events = push_all([
    'event:ready\ndata:{"heartbeatIntervalSeconds":15}\n\nevent:heartbeat\ndata:{}\n\nid:e1\nevent:order-accepted\ndata:{"orderId":1}\n\n',
  ])
  assert.deepEqual(
    events.map((event) => event.event),
    ['ready', 'heartbeat', 'order-accepted'],
  )
  assert.equal(events[2].id, 'e1')
  assert.equal(JSON.parse(events[2].data).orderId, 1)
})

test('필드·값·줄 끝 중간에서 나뉜 청크를 이어 붙인다', () => {
  const text = 'id:abc-1\nevent:order-accepted\ndata:{"orderId":42,"merged":true}\n\n'
  for (let splitIndex = 1; splitIndex < text.length; splitIndex += 1) {
    const events = push_all([text.slice(0, splitIndex), text.slice(splitIndex)])
    assert.equal(events.length, 1, `분할 위치 ${splitIndex}`)
    assert.equal(events[0].event, 'order-accepted')
    assert.equal(events[0].id, 'abc-1')
    assert.deepEqual(JSON.parse(events[0].data), { orderId: 42, merged: true })
  }
})

test('한 글자씩 들어와도 같은 결과', () => {
  const text = 'event:heartbeat\ndata:{}\n\nevent:order-accepted\ndata:{"orderId":7}\n\n'
  const events = push_all([...text])
  assert.deepEqual(
    events.map((event) => event.event),
    ['heartbeat', 'order-accepted'],
  )
})

test('CRLF·CR 줄 끝과 청크 경계의 \\r\\n 을 처리한다', () => {
  const events = push_all(['event: ready\r', '\ndata: {"a":1}\r\n\r', '\nevent:heartbeat\rdata:{}\r\r'])
  assert.deepEqual(
    events.map((event) => [event.event, event.data]),
    [
      ['ready', '{"a":1}'],
      ['heartbeat', '{}'],
    ],
  )
})

test('주석(heartbeat 주석 포함)·data 없는 이벤트·알 수 없는 필드는 무시한다', () => {
  const events = push_all([': keep-alive\n\nevent:empty\n\nretry:1000\nfoo:bar\ndata:x\n\n'])
  assert.deepEqual(events, [{ event: 'message', data: 'x', id: '' }])
})

test('여러 data 줄은 줄바꿈으로 합친다', () => {
  const events = push_all(['data:first\ndata:second\n\n'])
  assert.equal(events[0].data, 'first\nsecond')
})

test('빈 줄이 오기 전의 이벤트는 아직 내보내지 않는다', () => {
  const parser = create_sse_parser()
  assert.deepEqual(parser.push('event:order-accepted\ndata:{"orderId":1}\n'), [])
  assert.equal(parser.push('\n').length, 1)
})

test('스트림 맨 앞의 BOM 을 무시한다', () => {
  const events = push_all(['﻿event:ready\ndata:{}\n\n'])
  assert.equal(events[0].event, 'ready')
})
