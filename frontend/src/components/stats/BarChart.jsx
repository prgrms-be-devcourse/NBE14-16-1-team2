/**
 * CSS 막대그래프 (차트 라이브러리 없이)
 * - items: [{ key, label, value, detail }]  label은 막대 아래 글자, detail은 마우스를 올렸을 때·표에 보이는 설명
 * - 막대 높이 = 값 ÷ 최댓값. 값이 0이면 높이 0 (바닥선만 보임)
 * - labelEvery: 막대가 많을 때 아래 글자를 n개마다 하나씩만 보여 준다. (일별 30일 등)
 * - 화면 읽기 도구를 위해 같은 내용을 숨긴 표로도 제공한다.
 */
function BarChart({ title, items, formatValue, labelEvery = 1 }) {
  const maxValue = Math.max(0, ...items.map((item) => item.value))

  return (
    <figure className="bar-chart">
      <div className="bar-chart__plot" aria-hidden="true">
        {items.map((item, index) => {
          const heightPercent = maxValue === 0 ? 0 : (item.value / maxValue) * 100
          const showLabel = index % labelEvery === 0 || index === items.length - 1
          return (
            <div key={item.key} className="bar-chart__column" title={`${item.detail}: ${formatValue(item.value)}`}>
              <div className="bar-chart__track">
                <div
                  className={item.value > 0 ? 'bar-chart__bar' : 'bar-chart__bar bar-chart__bar--empty'}
                  style={{ height: `${heightPercent}%` }}
                />
              </div>
              <span className="bar-chart__label">{showLabel ? item.label : ''}</span>
            </div>
          )
        })}
      </div>

      <table className="visually-hidden">
        <caption>{title}</caption>
        <thead>
          <tr>
            <th scope="col">구분</th>
            <th scope="col">값</th>
          </tr>
        </thead>
        <tbody>
          {items.map((item) => (
            <tr key={item.key}>
              <th scope="row">{item.detail}</th>
              <td>{formatValue(item.value)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </figure>
  )
}

export default BarChart
