import { useEffect, useRef } from 'react'
import { Button } from '../common/index.js'
import { format_price } from '../../api/productApi.js'

/** "2026-12-01" → "12월 1일 (화)". 시간대 영향을 받지 않도록 날짜 문자열을 직접 나눠서 만든다. */
function format_delivery_date(deliveryDate) {
  const [year, month, day] = String(deliveryDate).split('-').map(Number)
  if (!year || !month || !day) {
    return String(deliveryDate)
  }
  const weekday = new Date(year, month - 1, day).toLocaleDateString('ko-KR', { weekday: 'short' })
  return `${month}월 ${day}일 (${weekday})`
}

/**
 * 주문 완료 안내 (POST /api/orders 응답)
 * - merged가 true면 같은 이메일·배송일·주소의 기존 주문에 합쳐진 것이다. 금액·상품은 합쳐진 주문 전체 기준이다.
 * props
 *  - order: { orderId, email, address, zipcode, deliveryDate, merged, totalPrice, items: [{ productId, productName, quantity, orderPrice }] }
 *  - onClose(): 안내 닫기
 */
function OrderResult({ order, onClose }) {
  const title = order.merged ? '기존 주문에 합쳐졌습니다' : '주문이 완료되었습니다'
  const resultRef = useRef(null)

  // 새 결과가 나오면 안내로 포커스를 옮긴다. 모바일에서는 주문 폼 아래에 있다가 위의 결과로 화면이 이동한다.
  useEffect(() => {
    resultRef.current?.focus()
  }, [order])

  return (
    <section
      ref={resultRef}
      className="order-result"
      role="status"
      aria-labelledby="order-result-title"
      tabIndex={-1}
    >
      <h2 id="order-result-title" className="order-result__title">
        {title}
      </h2>

      {order.merged && (
        <p className="form-notice">
          같은 이메일·배송일·주소의 주문이 있어 하나의 주문으로 합쳤어요. 아래 내용은 합쳐진 주문 전체 기준입니다.
        </p>
      )}

      <dl className="order-result__summary">
        <div>
          <dt>주문 번호</dt>
          <dd>#{order.orderId}</dd>
        </div>
        <div>
          <dt>배송 예정일</dt>
          <dd>{format_delivery_date(order.deliveryDate)}</dd>
        </div>
        <div>
          <dt>이메일</dt>
          <dd className="text-break">{order.email}</dd>
        </div>
        <div>
          <dt>배송지</dt>
          <dd className="text-break">
            {order.address} ({order.zipcode})
          </dd>
        </div>
      </dl>

      <ul className="order-result__items">
        {order.items.map((item) => (
          <li key={item.productId} className="order-result__item">
            <span className="text-break">
              {item.productName} × {item.quantity}
            </span>
            <span>{format_price(item.orderPrice * item.quantity)}</span>
          </li>
        ))}
      </ul>

      <p className="order-result__total">
        <span>총 결제 금액</span>
        <strong>{format_price(order.totalPrice)}</strong>
      </p>

      <Button variant="secondary" onClick={onClose}>
        확인
      </Button>
    </section>
  )
}

export default OrderResult
