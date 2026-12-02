import { Button } from '../common/index.js'
import { format_date_time } from '../../api/orderApi.js'
import { format_price } from '../../api/productApi.js'

/**
 * 관리자 실시간 주문 알림 팝업 (페이지 안 표시, 브라우저 시스템 알림 권한을 요구하지 않음)
 * - 최대 3개만 보여 주고 나머지는 "외 N건"으로 알린다.
 * - 각 알림은 role="status"로 화면 낭독기에 공손하게(polite) 읽힌다.
 * - "주문 확인"은 관리자 주문 화면으로 이동해 해당 주문 상세를 연다. (고객·관리자 화면 공통)
 *   · blockedEventId: 열려 있는 창(수정 폼·확인 창 등)이 있어 이동하지 않은 알림 → 안내 문구
 *   · confirmEventId: 고객 화면 등에서 이동 전 확인을 기다리는 알림 → "이동" / "머무르기" 버튼
 * - 알림 내용은 서버가 보낸 최소 정보(주문 번호·접수 시각·병합 여부·수량·금액)뿐이며 고객 개인정보·토큰은 없다.
 */
function OrderNotificationToasts({
  notifications,
  hiddenCount,
  connectionNotice,
  blockedEventId,
  confirmEventId,
  onOpenOrder,
  onConfirmOpenOrder,
  onCancelOpenOrder,
  onDismiss,
  onDismissHidden,
  onDismissConnectionNotice,
}) {
  if (notifications.length === 0 && hiddenCount === 0 && !connectionNotice) {
    return null
  }

  return (
    <section className="order-toasts" aria-label="실시간 주문 알림">
      {connectionNotice && (
        <div className="order-toast order-toast--info" role="status">
          <p className="order-toast__text">{connectionNotice}</p>
          <button
            type="button"
            className="icon-button order-toast__close"
            aria-label="연결 안내 닫기"
            onClick={onDismissConnectionNotice}
          >
            ×
          </button>
        </div>
      )}

      {notifications.map((notification) => {
        const title = notification.merged ? '추가 주문이 접수되었습니다' : '새 주문이 접수되었습니다'
        return (
          <article key={notification.eventId} className="order-toast" role="status" aria-label={title}>
            <div className="order-toast__header">
              <p className="order-toast__title">{title}</p>
              <button
                type="button"
                className="icon-button order-toast__close"
                aria-label={`주문 ${notification.orderId} 알림 닫기`}
                onClick={() => onDismiss(notification.eventId)}
              >
                ×
              </button>
            </div>
            <p className="order-toast__text">
              주문 #{notification.orderId}
              <span className={`order-toast__badge${notification.merged ? ' order-toast__badge--merged' : ''}`}>
                {notification.merged ? '기존 주문에 병합' : '새 주문'}
              </span>
            </p>
            <p className="order-toast__meta">
              접수 {format_date_time(notification.acceptedAt)} · 이번 접수 {notification.addedQuantity}개 ·{' '}
              {format_price(notification.addedAmount)}
              {notification.merged &&
                ` · 병합 후 ${notification.orderTotalQuantity}개 · ${format_price(notification.orderTotalAmount)}`}
            </p>
            {notification.eventId === blockedEventId && (
              <p className="order-toast__hint">열려 있는 창을 먼저 닫거나 저장한 뒤 다시 눌러 주세요.</p>
            )}
            {notification.eventId === confirmEventId ? (
              <>
                <p className="order-toast__hint">
                  관리자 주문 화면으로 이동하면 이 화면의 장바구니·작성 중인 주문 내용이 사라질 수 있습니다. 이동할까요?
                </p>
                <div className="order-toast__actions">
                  <Button variant="secondary" onClick={onCancelOpenOrder}>
                    머무르기
                  </Button>
                  <Button variant="primary" onClick={() => onConfirmOpenOrder(notification)}>
                    이동
                  </Button>
                </div>
              </>
            ) : (
              <div className="order-toast__actions">
                <Button variant="primary" onClick={() => onOpenOrder(notification)}>
                  주문 확인
                </Button>
              </div>
            )}
          </article>
        )
      })}

      {hiddenCount > 0 && (
        <div className="order-toast order-toast--info" role="status">
          <p className="order-toast__text">이전 알림 {hiddenCount}건은 주문 목록에서 확인하세요.</p>
          <button
            type="button"
            className="icon-button order-toast__close"
            aria-label="이전 알림 모두 닫기"
            onClick={onDismissHidden}
          >
            ×
          </button>
        </div>
      )}
    </section>
  )
}

export default OrderNotificationToasts
