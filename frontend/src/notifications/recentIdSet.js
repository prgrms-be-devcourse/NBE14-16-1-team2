/**
 * 최근 본 이벤트 ID 보관 (중복 알림 방지용). 오래된 ID부터 지워 최대 maxSize개만 유지한다.
 * add(id)는 처음 보는 ID면 true, 이미 본 ID면 false를 돌려준다.
 */
export function create_recent_id_set(maxSize) {
  const ids = new Set()

  function add(id) {
    if (typeof id !== 'string' || id.length === 0) {
      return true // ID가 없으면 중복 판단을 할 수 없으므로 표시는 한다
    }
    if (ids.has(id)) {
      return false
    }
    ids.add(id)
    while (ids.size > maxSize) {
      const oldestId = ids.values().next().value
      ids.delete(oldestId)
    }
    return true
  }

  return { add, size: () => ids.size }
}
