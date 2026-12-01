import { useCallback, useMemo, useState } from 'react'
import { Button, EmptyState, ErrorState, LoadingState, PageHeader } from '../../components/common/index.js'
import BarChart from '../../components/stats/BarChart.jsx'
import StatCard from '../../components/stats/StatCard.jsx'
import useAsyncData from '../../components/stats/useAsyncData.js'
import {
  get_daily_sales,
  get_monthly_sales,
  get_period_range,
  get_stats_summary,
  get_top_products,
  periodOptions,
} from '../../api/statsApi.js'
import { format_price, get_origin_label } from '../../api/productApi.js'
import { get_order_status_label } from '../../api/orderApi.js'

const statusKeys = [
  { key: 'ordered', status: 'ORDERED' },
  { key: 'shipping', status: 'SHIPPING' },
  { key: 'delivered', status: 'DELIVERED' },
  { key: 'cancelled', status: 'CANCELLED' },
]

// "2026-11-30" → "11/30"
function to_short_date(dateText) {
  return dateText.slice(5).replace('-', '/')
}

function format_count(count, unit) {
  return `${Number(count).toLocaleString('ko-KR')}${unit}`
}

/**
 * 관리자 통계 화면 (/admin/stats, 심화 과제)
 * - 기간(최근 7일·30일)을 고르면 요약·일별 매출·많이 팔린 원두를 다시 불러온다.
 * - 월별 매출은 연도를 따로 고른다.
 * - 매출은 취소 주문을 뺀 주문 당시 가격 × 수량이다. (서버 계산, README 7-7)
 * - 관리자 보호 라우트 안에 있어 로그인한 관리자만 들어올 수 있고, API도 관리자 토큰을 검사한다.
 */
function AdminStatsPage() {
  // 올해는 화면을 처음 열 때 한 번만 계산한다. (렌더링마다 new Date()를 부르지 않도록)
  const [currentYear] = useState(() => new Date().getFullYear())
  const [period, setPeriod] = useState('last30')
  const [year, setYear] = useState(currentYear)

  const range = useMemo(() => get_period_range(period), [period])

  const load_period_stats = useCallback(
    () =>
      Promise.all([get_stats_summary(range), get_daily_sales(range), get_top_products({ ...range, limit: 3 })]).then(
        ([summary, dailySales, topProducts]) => ({ summary, dailySales, topProducts }),
      ),
    [range],
  )
  const load_monthly_sales = useCallback(() => get_monthly_sales(year), [year])

  const periodStats = useAsyncData(load_period_stats, '통계를 불러오지 못했습니다.')
  const monthlyStats = useAsyncData(load_monthly_sales, '월별 매출을 불러오지 못했습니다.')

  function render_period_stats() {
    if (periodStats.loadError) {
      return (
        <ErrorState
          title="통계를 불러오지 못했습니다"
          message={periodStats.loadError}
          onRetry={periodStats.reload}
          isRetrying={periodStats.isLoading}
        />
      )
    }
    if (!periodStats.data) {
      return <LoadingState message="통계를 불러오는 중입니다…" />
    }

    const { summary, dailySales, topProducts } = periodStats.data
    const dailyItems = dailySales.map((day) => ({
      key: day.date,
      label: to_short_date(day.date),
      value: day.sales,
      detail: `${day.date} (주문 ${day.orderCount}건)`,
    }))

    return (
      <div className="stats-period" aria-busy={periodStats.isLoading || undefined}>
        <p className="stats-period__range">
          기간 {summary.from} ~ {summary.to} · 취소 주문 제외
        </p>

        <div className="stats-cards">
          <StatCard
            label="총매출"
            value={format_price(summary.totalSales)}
            description={`판매 수량 ${format_count(summary.itemQuantity, '개')}`}
          />
          <StatCard label="주문 수" value={format_count(summary.orderCount, '건')} description="병합된 주문은 1건으로 취급" />
          <StatCard label="평균 주문 금액" value={format_price(summary.averageOrderAmount)} description="총매출 ÷ 주문 수" />
          <StatCard
            label="오늘 배송 예정"
            value={format_count(summary.todayDelivery.orderCount, '건')}
            description={`${summary.todayDelivery.date} · ${format_price(summary.todayDelivery.sales)}`}
          />
        </div>

        <section className="stats-section" aria-labelledby="daily-sales-title">
          <h2 id="daily-sales-title" className="stats-section__title">
            일별 매출
          </h2>
          {summary.totalSales === 0 ? (
            <EmptyState title="이 기간에 판매가 없습니다" description="다른 기간을 선택해 보세요." />
          ) : (
            <BarChart
              title="일별 매출"
              items={dailyItems}
              formatValue={format_price}
              labelEvery={dailyItems.length > 14 ? 5 : 1}
            />
          )}
        </section>

        <div className="stats-split">
          <section className="stats-section" aria-labelledby="top-products-title">
            <h2 id="top-products-title" className="stats-section__title">
              많이 팔린 원두 Top 3
            </h2>
            {topProducts.length === 0 ? (
              <EmptyState title="판매된 원두가 없습니다" />
            ) : (
              <div className="admin-table-wrap stats-top">
                <table className="admin-table">
                  <caption className="visually-hidden">많이 팔린 원두 (판매 수량 순)</caption>
                  <thead>
                    <tr>
                      <th scope="col">순위</th>
                      <th scope="col">상품명</th>
                      <th scope="col" className="admin-table__number">
                        판매 수량
                      </th>
                      <th scope="col" className="admin-table__number">
                        매출
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {topProducts.map((product) => (
                      <tr key={product.productId}>
                        <td>
                          <span className="stats-top__rank">{product.rank}</span>
                        </td>
                        <td className="admin-table__name text-break">
                          {product.productName}
                          <span className="stats-top__origin">{get_origin_label(product.origin)}</span>
                          {product.isDeleted && (
                            <span className="status-badge status-badge--deleted stats-top__badge">판매 중지</span>
                          )}
                        </td>
                        <td className="admin-table__number">{format_count(product.quantity, '개')}</td>
                        <td className="admin-table__number">{format_price(product.sales)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          <section className="stats-section" aria-labelledby="status-counts-title">
            <h2 id="status-counts-title" className="stats-section__title">
              주문 상태
            </h2>
            <ul className="stats-status">
              {statusKeys.map(({ key, status }) => (
                <li key={key} className="stats-status__item">
                  <span className={`status-badge status-badge--${key}`}>{get_order_status_label(status)}</span>
                  <span className="stats-status__count">{format_count(summary.statusCounts[key], '건')}</span>
                </li>
              ))}
            </ul>
            <p className="stats-section__note">기간 안에 접수된 주문 기준 (취소 포함)</p>
          </section>
        </div>
      </div>
    )
  }

  function render_monthly_stats() {
    if (monthlyStats.loadError) {
      return (
        <ErrorState
          title="월별 매출을 불러오지 못했습니다"
          message={monthlyStats.loadError}
          onRetry={monthlyStats.reload}
          isRetrying={monthlyStats.isLoading}
        />
      )
    }
    if (!monthlyStats.data) {
      return <LoadingState message="월별 매출을 불러오는 중입니다…" />
    }

    const yearSales = monthlyStats.data.reduce((sum, month) => sum + month.sales, 0)
    if (yearSales === 0) {
      return <EmptyState title={`${year}년에는 판매가 없습니다`} />
    }
    const monthlyItems = monthlyStats.data.map((month) => ({
      key: month.month,
      label: `${month.month}월`,
      value: month.sales,
      detail: `${year}년 ${month.month}월 (주문 ${month.orderCount}건)`,
    }))
    return (
      <div aria-busy={monthlyStats.isLoading || undefined}>
        <p className="stats-section__note">
          {year}년 총매출 {format_price(yearSales)}
        </p>
        <BarChart title={`${year}년 월별 매출`} items={monthlyItems} formatValue={format_price} />
      </div>
    )
  }

  return (
    <section>
      <PageHeader
        title="통계"
        description="기간별 매출과 많이 팔린 원두를 확인합니다. 매출은 취소 주문을 뺀 주문 당시 가격 기준입니다."
        actions={
          <div className="stats-periods" role="group" aria-label="기간 선택">
            {periodOptions.map((option) => (
              <Button
                key={option.value}
                variant={period === option.value ? 'primary' : 'secondary'}
                aria-pressed={period === option.value}
                onClick={() => setPeriod(option.value)}
              >
                {option.label}
              </Button>
            ))}
          </div>
        }
      />

      {render_period_stats()}

      <section className="stats-section" aria-labelledby="monthly-sales-title">
        <div className="stats-section__header">
          <h2 id="monthly-sales-title" className="stats-section__title">
            월별 매출
          </h2>
          <div className="stats-year">
            <Button variant="secondary" onClick={() => setYear(year - 1)} aria-label="이전 해">
              ◀
            </Button>
            <span className="stats-year__label">{year}년</span>
            <Button
              variant="secondary"
              onClick={() => setYear(year + 1)}
              disabled={year >= currentYear}
              aria-label="다음 해"
            >
              ▶
            </Button>
          </div>
        </div>
        {render_monthly_stats()}
      </section>
    </section>
  )
}

export default AdminStatsPage
