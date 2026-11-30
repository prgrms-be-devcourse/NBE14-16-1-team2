/*
 * 관리자 통계 API 요청 모듈 (README 7-7)
 * - 모든 요청은 request_admin(Bearer 토큰 자동 첨부, 401 처리)을 쓴다.
 * - 날짜는 yyyy-MM-dd 문자열. 비어 있는 값은 보내지 않으며, 서버가 기본값(최근 30일, 올해)을 쓴다.
 * - 매출은 취소 주문을 뺀 주문 당시 가격 × 수량이다. (서버 계산)
 */
import { request_admin } from './adminApi.js'

const statsPath = '/api/admin/stats'

function build_query(params) {
  const searchParams = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      searchParams.append(key, String(value))
    }
  })
  const query = searchParams.toString()
  return query ? `?${query}` : ''
}

/** 기간 요약: { from, to, totalSales, orderCount, averageOrderAmount, itemQuantity, statusCounts, todayDelivery } */
export function get_stats_summary({ from, to } = {}) {
  return request_admin(`${statsPath}/summary${build_query({ from, to })}`)
}

/** 일별 매출: [{ date, orderCount, sales }] (기간의 모든 날짜) */
export function get_daily_sales({ from, to } = {}) {
  return request_admin(`${statsPath}/daily-sales${build_query({ from, to })}`)
}

/** 월별 매출: [{ month, orderCount, sales }] (1~12월) */
export function get_monthly_sales(year) {
  return request_admin(`${statsPath}/monthly-sales${build_query({ year })}`)
}

/** 많이 팔린 원두: [{ rank, productId, productName, origin, isDeleted, quantity, sales }] */
export function get_top_products({ from, to, limit } = {}) {
  return request_admin(`${statsPath}/top-products${build_query({ from, to, limit })}`)
}

/** Date → "2026-11-30" (브라우저 현지 날짜 기준) */
export function to_date_text(date) {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/** 기간 선택지. 오늘을 기준으로 { from, to } 를 만든다. */
export const periodOptions = [
  { value: 'last7', label: '최근 7일', days: 7 },
  { value: 'last30', label: '최근 30일', days: 30 },
]

/** 오늘까지 최근 n일 (오늘 포함). 모르는 값이면 최근 30일. */
export function get_period_range(periodValue, today = new Date()) {
  const days = periodOptions.find((option) => option.value === periodValue)?.days ?? 30
  const to = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  const from = new Date(to.getFullYear(), to.getMonth(), to.getDate() - (days - 1))
  return { from: to_date_text(from), to: to_date_text(to) }
}
