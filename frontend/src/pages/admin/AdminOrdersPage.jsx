import { useState } from 'react'
import { Button, EmptyState, ErrorState, LoadingState, PageHeader } from '../../components/common/index.js'
import OrderDetailModal from '../../components/order/OrderDetailModal.jsx'
import OrderFilter from '../../components/order/OrderFilter.jsx'
import useOrderList from '../../components/order/useOrderList.js'
import { format_date_time, get_order_status_label } from '../../api/orderApi.js'
import { format_price } from '../../api/productApi.js'

/**
 * 관리자 주문 관리 화면 (/admin/orders)
 * - 주문 목록을 최신순으로 보여 주고, 상태·배송 예정일·이메일로 검색한다.
 * - 401은 request_admin이 로그인 화면으로 보내므로 화면에서 따로 표시하지 않는다.
 */
function AdminOrdersPage() {
  const { orders, isLoading, loadError, search, reload } = useOrderList()

  // 상세 창에 띄울 주문. null이면 창이 닫힘
  const [detailOrder, setDetailOrder] = useState(null)

  function render_content() {
    if (loadError) {
      return (
        <ErrorState title="주문 목록을 불러오지 못했습니다" message={loadError} onRetry={reload} isRetrying={isLoading} />
      )
    }
    if (isLoading && orders.length === 0) {
      return <LoadingState message="주문 목록을 불러오는 중입니다…" />
    }
    if (orders.length === 0) {
      return <EmptyState title="주문이 없습니다" description="검색 조건을 바꿔 다시 찾아보세요." />
    }

    return (
      <div className="admin-table-wrap">
        <table className="admin-table">
          <caption className="visually-hidden">주문 목록 (최신순)</caption>
          <thead>
            <tr>
              <th scope="col">주문 번호</th>
              <th scope="col">이메일</th>
              <th scope="col">주소</th>
              <th scope="col">주문 시각</th>
              <th scope="col">배송 예정일</th>
              <th scope="col">상태</th>
              <th scope="col" className="admin-table__number">
                합계
              </th>
              <th scope="col">관리</th>
            </tr>
          </thead>
          <tbody>
            {orders.map((order) => (
              <tr key={order.orderId}>
                <td>{order.orderId}</td>
                <td>{order.email}</td>
                <td className="admin-table__name text-break">{order.address}</td>
                <td>{format_date_time(order.orderedAt)}</td>
                <td>{order.deliveryDate}</td>
                <td>
                  <span className={`status-badge status-badge--${order.status.toLowerCase()}`}>
                    {get_order_status_label(order.status)}
                  </span>
                </td>
                <td className="admin-table__number">{format_price(order.totalPrice)}</td>
                <td>
                  <div className="admin-table__actions">
                    <Button
                      variant="secondary"
                      onClick={() => setDetailOrder(order)}
                      aria-label={`주문 ${order.orderId} 상세`}
                    >
                      상세
                    </Button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    )
  }

  return (
    <section>
      <PageHeader title="주문 관리" description="접수된 주문을 최신순으로 확인하고 상태·배송 예정일·이메일로 찾습니다." />
      <OrderFilter onSearch={search} isSearching={isLoading} />
      {render_content()}

      {detailOrder && <OrderDetailModal order={detailOrder} onClose={() => setDetailOrder(null)} />}
    </section>
  )
}

export default AdminOrdersPage