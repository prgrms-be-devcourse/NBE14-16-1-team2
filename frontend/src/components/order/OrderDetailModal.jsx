import { Button, Modal } from '../common/index.js'
import { format_date_time, get_order_status_label } from '../../api/orderApi.js'
import { format_price } from '../../api/productApi.js'

/**
 * 주문 상세 창 (읽기 전용)
 * - 목록에서 받은 주문 객체를 그대로 보여 준다. (주문 상품까지 목록 응답에 들어 있음)
 * - 상품명·단가는 주문 당시 값이다. 이후 상품 가격이 바뀌어도 그대로다.
 */
function OrderDetailModal({ order, onClose }) {
  return (
    <Modal
      isOpen
      title={`주문 #${order.orderId}`}
      onClose={onClose}
      footer={
        <Button variant="secondary" onClick={onClose} data-autofocus>
          닫기
        </Button>
      }
    >
      <dl className="order-detail">
        <dt>상태</dt>
        <dd>
          <span className={`status-badge status-badge--${order.status.toLowerCase()}`}>
            {get_order_status_label(order.status)}
          </span>
        </dd>
        <dt>이메일</dt>
        <dd className="text-break">{order.email}</dd>
        <dt>주소</dt>
        <dd className="text-break">{order.address}</dd>
        <dt>우편번호</dt>
        <dd>{order.zipcode}</dd>
        <dt>주문 시각</dt>
        <dd>{format_date_time(order.orderedAt)}</dd>
        <dt>배송 예정일</dt>
        <dd>{order.deliveryDate}</dd>
      </dl>

      <div className="admin-table-wrap order-detail__items">
        <table className="admin-table order-detail__table">
          <caption className="visually-hidden">주문 상품 (주문 당시 상품명·단가)</caption>
          <thead>
            <tr>
              <th scope="col">상품명</th>
              <th scope="col" className="admin-table__number">
                단가
              </th>
              <th scope="col" className="admin-table__number">
                수량
              </th>
              <th scope="col" className="admin-table__number">
                금액
              </th>
            </tr>
          </thead>
          <tbody>
            {order.items.map((item) => (
              <tr key={item.orderItemId}>
                <td className="admin-table__name text-break">{item.productName}</td>
                <td className="admin-table__number">{format_price(item.orderPrice)}</td>
                <td className="admin-table__number">{item.quantity}</td>
                <td className="admin-table__number">{format_price(item.orderPrice * item.quantity)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <p className="order-detail__total">
        합계 <strong>{format_price(order.totalPrice)}</strong>
      </p>
    </Modal>
  )
}

export default OrderDetailModal