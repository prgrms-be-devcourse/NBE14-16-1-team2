import { useCallback, useEffect, useRef, useState } from 'react'
import { report_admin_unauthorized } from '../api/adminApi.js'
import { build_api_url } from '../api/apiClient.js'
import { read_admin_token } from '../auth/adminTokenStorage.js'
import { start_admin_notification_stream } from './adminNotificationStream.js'
import { create_recent_id_set } from './recentIdSet.js'

const streamPath = '/api/admin/notifications/stream'
const maxVisibleNotifications = 3 // 화면에 동시에 보여 줄 알림 수 (나머지는 "외 N건"으로만 표시)
const maxKeptNotifications = 30 // 닫지 않은 알림을 기억할 최대 수 (넘으면 오래된 것부터 버림)
const maxRememberedEventIds = 200 // 중복 판단용으로 기억할 이벤트 ID 수

/**
 * 관리자 실시간 주문 알림 구독 (AdminOrderNotificationHost에서 한 번만 사용)
 * - isAuthenticated일 때만 연결한다. 로그아웃·토큰 만료 시 연결·재접속 타이머를 정리하고 남은 알림도 비운다.
 * - Host가 페이지 밖에 있어 고객·관리자 화면 이동으로 다시 연결하지 않는다.
 * - StrictMode의 effect 두 번 실행에도 이전 연결을 stop()하므로 연결이 남지 않는다.
 * - 같은 eventId는 한 번만 표시한다. (기억하는 ID 수는 제한)
 * - 401·토큰 만료는 기존 관리자 401 처리(report_admin_unauthorized)로 넘긴다.
 *
 * 반환: { notifications(최대 3개), hiddenCount, connectionNotice, dismiss_notification,
 *        dismiss_hidden_notifications, dismiss_connection_notice }
 */
function useAdminOrderNotifications(isAuthenticated) {
  const [notifications, setNotifications] = useState([])
  const [connectionNotice, setConnectionNotice] = useState('')
  const seenEventIdsRef = useRef(null)

  // 로그아웃·토큰 만료로 로그인 상태가 풀리면 남은 알림과 연결 안내를 비운다. (렌더 중 상태 조정, effect 불필요)
  const [previousIsAuthenticated, setPreviousIsAuthenticated] = useState(isAuthenticated)
  if (previousIsAuthenticated !== isAuthenticated) {
    setPreviousIsAuthenticated(isAuthenticated)
    if (!isAuthenticated) {
      setNotifications([])
      setConnectionNotice('')
    }
  }

  if (seenEventIdsRef.current === null) {
    seenEventIdsRef.current = create_recent_id_set(maxRememberedEventIds)
  }

  useEffect(() => {
    if (!isAuthenticated) {
      return undefined
    }
    let streamUrl
    try {
      streamUrl = build_api_url(streamPath)
    } catch {
      return undefined // VITE_API_BASE_URL 미설정 (apiClient가 콘솔에 안내)
    }

    const stream = start_admin_notification_stream({
      url: streamUrl,
      getToken: read_admin_token,
      onUnauthorized: report_admin_unauthorized,
      onOrderAccepted: (data) => {
        if (!seenEventIdsRef.current.add(data.eventId)) {
          return
        }
        setNotifications((previousNotifications) => [data, ...previousNotifications].slice(0, maxKeptNotifications))
      },
      onReconnected: () => {
        setConnectionNotice('실시간 알림 연결이 잠시 끊겼다가 다시 연결되었습니다. 끊긴 동안의 주문은 주문 목록에서 확인하세요.')
      },
    })
    return () => stream.stop()
  }, [isAuthenticated])

  const dismiss_notification = useCallback((eventId) => {
    setNotifications((previousNotifications) =>
      previousNotifications.filter((notification) => notification.eventId !== eventId),
    )
  }, [])

  // 화면에 보이지 않는 오래된 알림을 모두 지운다
  const dismiss_hidden_notifications = useCallback(() => {
    setNotifications((previousNotifications) => previousNotifications.slice(0, maxVisibleNotifications))
  }, [])

  const dismiss_connection_notice = useCallback(() => setConnectionNotice(''), [])

  // 로그인하지 않은 상태에서는 알림을 보여 주지 않는다 (위에서 비우기 전 한 번의 렌더에서도 숨김)
  const keptNotifications = isAuthenticated ? notifications : []
  return {
    notifications: keptNotifications.slice(0, maxVisibleNotifications),
    hiddenCount: Math.max(keptNotifications.length - maxVisibleNotifications, 0),
    connectionNotice: isAuthenticated ? connectionNotice : '',
    dismiss_notification,
    dismiss_hidden_notifications,
    dismiss_connection_notice,
  }
}

export default useAdminOrderNotifications
