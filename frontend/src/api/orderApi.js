/*
 * 관리자 주문 API 요청 모듈
 * - 모든 요청은 request_admin(Bearer 토큰 자동 첨부, 401 처리)을 쓴다.
 * - 실패하면 apiClient.js의 ApiError를 그대로 던진다. 화면에서 error.message로 안내한다.
 */
import { request_admin } from './adminApi.js'

const adminOrdersPath = '/api/admin/orders'

/** 주문 상태 선택지. 값은 백엔드 OrderStatus enum과 같아야 한다. */
export const orderStatusOptions = [
  { value: 'ORDERED', label: '주문 완료' },
  { value: 'SHIPPING', label: '배송 중' },
  { value: 'DELIVERED', label: '배송 완료' },
  { value: 'CANCELLED', label: '취소됨' },
]

/** 상태 값(ORDERED)을 화면 문구(주문 완료)로 바꾼다. 모르는 값은 그대로 보여 준다. */
export function get_order_status_label(status) {
  return orderStatusOptions.find((option) => option.value === status)?.label ?? status
}

/** "2026-11-30T13:05:12" → "2026-11-30 13:05" */
export function format_date_time(dateTime) {
  if (!dateTime) {
    return '-'
  }
  return String(dateTime).slice(0, 16).replace('T', ' ')
}

/** 한 페이지에 보여 줄 주문 수 */
export const orderPageSize = 10

/**
 * 관리자 주문 목록 (최신순, 페이지 단위).
 * filters = { status, email, address, deliveryDateFrom, deliveryDateTo } 중 비어 있는 값은 보내지 않는다.
 * 응답: { content: [주문...], page, size, totalElements, totalPages }
 */
export function get_admin_orders(filters = {}, page = 0) {
  const params = new URLSearchParams()
  Object.entries(filters).forEach(([key, value]) => {
    const trimmedValue = typeof value === 'string' ? value.trim() : value
    if (trimmedValue) {
      params.append(key, trimmedValue)
    }
  })
  params.append('page', String(page))
  params.append('size', String(orderPageSize))
  return request_admin(`${adminOrdersPath}?${params.toString()}`)
}

/** 관리자 주문 상세 (실시간 알림의 "주문 확인"에서 검색 조건·페이지와 관계없이 한 건을 조회) */
export function get_admin_order(orderId) {
  return request_admin(`${adminOrdersPath}/${orderId}`)
}

/** 주문 수정 (전체 교체). orderForm: { address, zipcode, items: [{ productId, quantity }] } */
export function update_order(orderId, orderForm) {
  return request_admin(`${adminOrdersPath}/${orderId}`, { method: 'PUT', body: orderForm })
}

/** 주문 취소 (ORDERED 상태에서만 가능) */
export function cancel_order(orderId) {
  return request_admin(`${adminOrdersPath}/${orderId}/status`, { method: 'PUT', body: { status: 'CANCELLED' } })
}

/** 주문 삭제 (204, 응답 본문 없음. 주문 상세도 함께 삭제되며 되돌릴 수 없음) */
export function delete_order(orderId) {
  return request_admin(`${adminOrdersPath}/${orderId}`, { method: 'DELETE' })
}