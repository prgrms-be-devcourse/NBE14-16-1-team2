import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { useAdminAuth } from '../auth/adminAuthContext.js'
import OrderNotificationToasts from '../components/notification/OrderNotificationToasts.jsx'
import { decide_order_check_action } from './orderCheckAction.js'
import useAdminOrderNotifications from './useAdminOrderNotifications.js'

/**
 * 관리자 실시간 주문 알림 (화면 공통)
 * - App의 Routes 옆(AdminAuthProvider·라우터 안)에 한 번만 둔다. 페이지가 바뀌어도 다시 마운트되지 않으므로
 *   고객 화면 ↔ 관리자 화면을 오가도 한 탭에서 SSE 연결은 하나다.
 * - 관리자 로그인 상태(토큰 있음)일 때만 연결한다. 토큰이 유효한지는 서버의 Bearer 검증이 판단하고,
 *   401·토큰 만료는 기존 관리자 인증 만료 처리로 넘어간다. 일반 고객(토큰 없음)에게는 연결도 팝업도 없다.
 * - 알림 수신만으로는 이동·목록 새로고침·폼 초기화를 하지 않는다. 팝업만 띄운다.
 * - "주문 확인"을 누르면 관리자 주문 화면으로 이동해 해당 주문 상세를 연다. (AdminOrdersPage가 location.state를 읽음)
 *   · 모달이 열려 있으면 이동하지 않고 안내만 한다. (수정 폼 내용 보호)
 *   · 고객 화면에서는 장바구니·작성 중인 주문이 사라질 수 있으므로 팝업 안에서 한 번 더 확인한다.
 */
function AdminOrderNotificationHost() {
  const { isAuthenticated } = useAdminAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const orderNotifications = useAdminOrderNotifications(isAuthenticated)
  // 열린 창 때문에 이동하지 못한 알림 / 이동 전 확인을 기다리는 알림
  const [blockedEventId, setBlockedEventId] = useState(null)
  const [confirmEventId, setConfirmEventId] = useState(null)

  function navigate_to_order(notification) {
    setBlockedEventId(null)
    setConfirmEventId(null)
    orderNotifications.dismiss_notification(notification.eventId)
    navigate('/admin/orders', {
      state: { notifiedOrderId: notification.orderId, notificationEventId: notification.eventId },
    })
  }

  function handle_open_order(notification) {
    const action = decide_order_check_action({
      pathname: location.pathname,
      hasOpenDialog: Boolean(document.querySelector('[role="dialog"][aria-modal="true"]')),
    })
    if (action === 'blocked') {
      setConfirmEventId(null)
      setBlockedEventId(notification.eventId)
      return
    }
    if (action === 'confirm') {
      setBlockedEventId(null)
      setConfirmEventId(notification.eventId)
      return
    }
    navigate_to_order(notification)
  }

  // 확인 단계에서도 그사이 창이 열렸으면 이동하지 않는다
  function handle_confirm_open_order(notification) {
    if (document.querySelector('[role="dialog"][aria-modal="true"]')) {
      setConfirmEventId(null)
      setBlockedEventId(notification.eventId)
      return
    }
    navigate_to_order(notification)
  }

  function handle_dismiss(eventId) {
    if (eventId === confirmEventId) {
      setConfirmEventId(null)
    }
    if (eventId === blockedEventId) {
      setBlockedEventId(null)
    }
    orderNotifications.dismiss_notification(eventId)
  }

  if (!isAuthenticated) {
    return null
  }

  return (
    <OrderNotificationToasts
      notifications={orderNotifications.notifications}
      hiddenCount={orderNotifications.hiddenCount}
      connectionNotice={orderNotifications.connectionNotice}
      blockedEventId={blockedEventId}
      confirmEventId={confirmEventId}
      onOpenOrder={handle_open_order}
      onConfirmOpenOrder={handle_confirm_open_order}
      onCancelOpenOrder={() => setConfirmEventId(null)}
      onDismiss={handle_dismiss}
      onDismissHidden={orderNotifications.dismiss_hidden_notifications}
      onDismissConnectionNotice={orderNotifications.dismiss_connection_notice}
    />
  )
}

export default AdminOrderNotificationHost
