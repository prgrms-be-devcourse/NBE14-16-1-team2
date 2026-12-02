/*
 * SSE(text/event-stream) 파서 (fetch 스트리밍용)
 * - EventSource는 Authorization 헤더를 보낼 수 없어 fetch로 받은 텍스트를 직접 해석한다.
 * - 청크가 줄·이벤트 중간에서 나뉘어도, 한 청크에 여러 이벤트가 들어와도 올바르게 모은다.
 * - 줄 끝: \n, \r\n, \r 모두 허용 (\r 다음 \n이 다음 청크에 와도 한 줄로 처리)
 * - ':'로 시작하는 줄은 주석으로 무시한다. 빈 줄에서 이벤트 하나를 내보낸다.
 * - data가 없는 이벤트는 내보내지 않는다. (SSE 표준)
 */

/** 새 파서를 만든다. push(텍스트)마다 완성된 이벤트 배열 [{ event, data, id }]을 돌려준다. */
export function create_sse_parser() {
  let buffer = ''
  let isFirstChunk = true
  let hasPendingCarriageReturn = false
  let dataLines = []
  let eventName = ''
  let eventId = ''

  function dispatch_event(completedEvents) {
    if (dataLines.length > 0) {
      completedEvents.push({ event: eventName || 'message', data: dataLines.join('\n'), id: eventId })
    }
    dataLines = []
    eventName = ''
  }

  function process_line(line, completedEvents) {
    if (line === '') {
      dispatch_event(completedEvents)
      return
    }
    if (line.startsWith(':')) {
      return
    }
    const colonIndex = line.indexOf(':')
    const field = colonIndex === -1 ? line : line.slice(0, colonIndex)
    let value = colonIndex === -1 ? '' : line.slice(colonIndex + 1)
    if (value.startsWith(' ')) {
      value = value.slice(1)
    }
    if (field === 'data') {
      dataLines.push(value)
    } else if (field === 'event') {
      eventName = value
    } else if (field === 'id' && !value.includes('\0')) {
      eventId = value
    }
    // retry 등 그 밖의 필드는 사용하지 않는다 (재접속 간격은 클라이언트가 정함)
  }

  function push(textChunk) {
    const completedEvents = []
    let text = textChunk
    if (isFirstChunk && text.length > 0) {
      isFirstChunk = false
      if (text.startsWith('﻿')) {
        text = text.slice(1)
      }
    }
    // 이전 청크가 \r로 끝났고 이번 청크가 \n으로 시작하면 \r\n 한 줄 끝으로 본다
    if (hasPendingCarriageReturn && text.startsWith('\n')) {
      text = text.slice(1)
    }
    hasPendingCarriageReturn = false
    buffer += text

    const lineEndPattern = /\r\n|\r|\n/g
    let lineStart = 0
    let match
    while ((match = lineEndPattern.exec(buffer)) !== null) {
      process_line(buffer.slice(lineStart, match.index), completedEvents)
      lineStart = match.index + match[0].length
      if (match[0] === '\r' && lineStart === buffer.length) {
        hasPendingCarriageReturn = true
      }
    }
    buffer = buffer.slice(lineStart)
    return completedEvents
  }

  return { push }
}
