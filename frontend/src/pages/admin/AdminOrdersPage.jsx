import { useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import {
  Button,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  LoadingState,
  PageHeader,
} from '../../components/common/index.js'
import OrderDetailModal from '../../components/order/OrderDetailModal.jsx'
import OrderFilter from '../../components/order/OrderFilter.jsx'
import OrderFormModal from '../../components/order/OrderFormModal.jsx'
import OrderPagination from '../../components/order/OrderPagination.jsx'
import useOrderList from '../../components/order/useOrderList.js'
import {
  cancel_order,
  delete_order,
  format_date_time,
  get_admin_order,
  get_order_status_label,
  update_order,
} from '../../api/orderApi.js'
import { format_price } from '../../api/productApi.js'

/**
 * 관리자 주문 관리 화면 (/admin/orders)
 * - 주문 목록을 최신순으로 10개씩 보여 주고, 상태·이메일·주소·배송 예정일 기간으로 검색한다.
 * - 수정·취소는 주문 완료(ORDERED) 상태에서만 버튼이 보인다. (서버도 그 외 상태면 409)
 * - 삭제는 모든 상태에서 가능하며, 되돌릴 수 없으므로 확인창을 띄운다. (팀 합의)
 * - 수정 후 같은 이메일·배송일·주소의 다른 주문이 있으면 서버가 병합하고, 남은 주문을 돌려준다.
 * - 처리가 끝나면 목록을 서버에서 다시 불러온다.
 * - 401은 request_admin이 로그인 화면으로 보내므로 화면에서 따로 표시하지 않는다.
 * - 실시간 알림의 "주문 확인"으로 오면 주문 번호로 상세를 직접 조회한다. 목록의 검색 조건·페이지와 무관하다.
 *   이미 수정·취소·삭제·상세 창이 열려 있으면 덮어쓰지 않고 안내 문구만 보여 준다.
 */
function AdminOrdersPage() {
  const { orders, pageInfo, isLoading, loadError, search, go_to_page, reload } = useOrderList()
  const [notice, setNotice] = useState('')
  const [actionError, setActionError] = useState('')
  const location = useLocation()
  const navigate = useNavigate()
  // 알림에서 확인하려는 주문 번호. 목록과 독립적으로 상세 API를 호출한다.
  const [pendingNotifiedOrderId, setPendingNotifiedOrderId] = useState(null)

  // 상세 창에 띄울 주문. null이면 창이 닫힘
  const [detailOrder, setDetailOrder] = useState(null)

  // 수정 창에 띄울 주문. 열 때마다 key를 바꿔 이전 입력값이 남지 않게 한다
  const [editTarget, setEditTarget] = useState(null)
  const [editFormKey, setEditFormKey] = useState(0)

  // 취소·삭제 확인창에 띄울 주문. null이면 창이 닫힘
  const [cancelTarget, setCancelTarget] = useState(null)
  const [isCancelling, setIsCancelling] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState(null)
  const [isDeleting, setIsDeleting] = useState(false)

  // 비동기 조회 중 다른 창이 열려도 작성 중인 내용을 덮어쓰지 않는다.
  const hasOpenDialogRef = useRef(false)
  useEffect(() => {
    hasOpenDialogRef.current = Boolean(detailOrder || editTarget || cancelTarget || deleteTarget)
  }, [detailOrder, editTarget, cancelTarget, deleteTarget])

  // 알림 이동 상태를 소비한 뒤 비운다. 검색 조건과 현재 페이지는 그대로 유지한다.
  const notifiedOrderId = location.state?.notifiedOrderId ?? null
  const [handledLocationKey, setHandledLocationKey] = useState(null)
  if (notifiedOrderId !== null && handledLocationKey !== location.key) {
    setHandledLocationKey(location.key)
    setPendingNotifiedOrderId(notifiedOrderId)
  }
  useEffect(() => {
    if (notifiedOrderId !== null) {
      reload()
      navigate(`${location.pathname}${location.search}`, { replace: true, state: null })
    }
  }, [notifiedOrderId, location.pathname, location.search, navigate, reload])

  useEffect(() => {
    if (pendingNotifiedOrderId === null) {
      return undefined
    }
    let isIgnored = false
    get_admin_order(pendingNotifiedOrderId)
      .then((order) => {
        if (isIgnored) return
        if (hasOpenDialogRef.current) {
          setNotice(`주문 #${pendingNotifiedOrderId} 알림을 받았습니다. 진행 중인 작업을 마친 뒤 확인하세요.`)
        } else {
          setNotice('')
          setActionError('')
          setDetailOrder(order)
        }
      })
      .catch((error) => {
        if (isIgnored || error?.kind === 'unauthorized') return
        setActionError(error?.status === 404
          ? `주문 #${pendingNotifiedOrderId}을(를) 찾을 수 없습니다. 삭제되었거나 다른 주문에 병합되었을 수 있습니다.`
          : (error?.message ?? '알림 주문을 불러오지 못했습니다.'))
      })
      .finally(() => {
        if (!isIgnored) setPendingNotifiedOrderId(null)
      })
    return () => { isIgnored = true }
  }, [pendingNotifiedOrderId])

  function clear_messages() {
    setNotice('')
    setActionError('')
  }

  function open_edit_form(order) {
    clear_messages()
    setEditFormKey((previousKey) => previousKey + 1)
    setEditTarget(order)
  }

  // 실패하면 OrderFormModal이 오류를 받아 창 안에 보여 준다 (여기서 잡지 않음)
  async function handle_edit_submit(requestBody) {
    const editedOrderId = editTarget.orderId
    const updatedOrder = await update_order(editedOrderId, requestBody)
    if (updatedOrder.orderId !== editedOrderId) {
      setNotice(
        `주문 #${editedOrderId}을(를) 수정했고, 같은 이메일·배송일·주소의 주문 #${updatedOrder.orderId}에 합쳤습니다.`,
      )
    } else {
      setNotice(`주문 #${editedOrderId}을(를) 수정했습니다.`)
    }
    setEditTarget(null)
    reload()
  }

  function open_cancel_dialog(order) {
    clear_messages()
    setCancelTarget(order)
  }

  async function handle_cancel_confirm() {
    if (!cancelTarget || isCancelling) {
      return
    }
    setIsCancelling(true)
    try {
      await cancel_order(cancelTarget.orderId)
      setNotice(`주문 #${cancelTarget.orderId}을(를) 취소했습니다.`)
    } catch (error) {
      if (error?.kind !== 'unauthorized') {
        setActionError(error?.message ?? '주문을 취소하지 못했습니다.')
      }
    } finally {
      setIsCancelling(false)
      setCancelTarget(null)
    }
    reload()
  }

  function open_delete_dialog(order) {
    clear_messages()
    setDeleteTarget(order)
  }

  async function handle_delete_confirm() {
    if (!deleteTarget || isDeleting) {
      return
    }
    setIsDeleting(true)
    try {
      await delete_order(deleteTarget.orderId)
      setNotice(`주문 #${deleteTarget.orderId}을(를) 삭제했습니다.`)
    } catch (error) {
      if (error?.kind !== 'unauthorized') {
        setActionError(error?.message ?? '주문을 삭제하지 못했습니다.')
      }
    } finally {
      setIsDeleting(false)
      setDeleteTarget(null)
    }
    reload()
  }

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
      <>
        <p className="order-summary" role="status">
          총 {pageInfo.totalElements}건 · {pageInfo.page + 1} / {pageInfo.totalPages} 페이지
        </p>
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
              {orders.map((order) => {
                const isOrdered = order.status === 'ORDERED'
                return (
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
                        {isOrdered && (
                          <>
                            <Button
                              variant="secondary"
                              onClick={() => open_edit_form(order)}
                              aria-label={`주문 ${order.orderId} 수정`}
                            >
                              수정
                            </Button>
                            <Button
                              variant="secondary"
                              onClick={() => open_cancel_dialog(order)}
                              aria-label={`주문 ${order.orderId} 취소`}
                            >
                              취소
                            </Button>
                          </>
                        )}
                        <Button
                          variant="danger"
                          onClick={() => open_delete_dialog(order)}
                          aria-label={`주문 ${order.orderId} 삭제`}
                        >
                          삭제
                        </Button>
                      </div>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
        <OrderPagination
          page={pageInfo.page}
          totalPages={pageInfo.totalPages}
          onChange={go_to_page}
          disabled={isLoading}
        />
      </>
    )
  }

  return (
    <section>
      <PageHeader title="주문 관리" description="접수된 주문을 최신순으로 10개씩 확인하고 상태·이메일·주소·배송 예정일 기간으로 찾습니다." />
      <OrderFilter onSearch={search} isSearching={isLoading} />

      {notice && (
        <p className="form-notice admin-orders__message" role="status">
          {notice}
        </p>
      )}
      {actionError && (
        <p className="form-alert admin-orders__message" role="alert">
          <span className="form-alert__icon" aria-hidden="true">
            !
          </span>
          <span>
            <span className="visually-hidden">오류: </span>
            {actionError}
          </span>
        </p>
      )}

      {render_content()}

      {detailOrder && <OrderDetailModal order={detailOrder} onClose={() => setDetailOrder(null)} />}

      {editTarget && (
        <OrderFormModal
          key={editFormKey}
          order={editTarget}
          onSubmit={handle_edit_submit}
          onClose={() => setEditTarget(null)}
        />
      )}

      <ConfirmDialog
        isOpen={Boolean(cancelTarget)}
        title="주문을 취소할까요?"
        message={
          cancelTarget
            ? `주문 #${cancelTarget.orderId} (${cancelTarget.email})을(를) 취소합니다. 취소한 주문은 배송되지 않으며, 다시 주문 완료로 되돌릴 수 없습니다.`
            : ''
        }
        confirmLabel="주문 취소"
        cancelLabel="닫기"
        variant="danger"
        isLoading={isCancelling}
        onConfirm={handle_cancel_confirm}
        onCancel={() => setCancelTarget(null)}
      />

      <ConfirmDialog
        isOpen={Boolean(deleteTarget)}
        title="주문을 삭제할까요?"
        message={
          deleteTarget
            ? `주문 #${deleteTarget.orderId} (${deleteTarget.email})과 주문 상품이 모두 삭제됩니다. 삭제한 주문은 되돌릴 수 없습니다. 기록을 남기려면 삭제 대신 취소를 사용하세요.`
            : ''
        }
        confirmLabel="삭제"
        cancelLabel="닫기"
        variant="danger"
        isLoading={isDeleting}
        onConfirm={handle_delete_confirm}
        onCancel={() => setDeleteTarget(null)}
      />
    </section>
  )
}

export default AdminOrdersPage
