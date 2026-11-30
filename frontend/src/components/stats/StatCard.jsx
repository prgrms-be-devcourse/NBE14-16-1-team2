/**
 * 통계 숫자 카드 (제목 · 큰 숫자 · 보조 설명)
 */
function StatCard({ label, value, description }) {
  return (
    <div className="stat-card">
      <p className="stat-card__label">{label}</p>
      <p className="stat-card__value">{value}</p>
      {description && <p className="stat-card__description">{description}</p>}
    </div>
  )
}

export default StatCard
