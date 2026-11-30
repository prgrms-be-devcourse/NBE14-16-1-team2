import { useState } from 'react'
import { Button, InputField, SelectField } from '../common/index.js'
import { orderStatusOptions } from '../../api/orderApi.js'

const emptyFilters = { status: '', deliveryDate: '', email: '' }
const statusFilterOptions = [{ value: '', label: '전체' }, ...orderStatusOptions]

/**
 * 관리자 주문 검색 조건 (상태·배송 예정일·이메일)
 * - 입력하는 동안은 이 컴포넌트 안에만 들고 있다가, "검색"을 누르면 onSearch로 넘긴다.
 * - 이메일은 서버에서 정확히 같은 값만 찾는다. (일부만 입력하면 검색되지 않음)
 */
function OrderFilter({ onSearch, isSearching }) {
  const [filters, setFilters] = useState(emptyFilters)

  function handle_change(event) {
    const { name, value } = event.target
    setFilters((previousFilters) => ({ ...previousFilters, [name]: value }))
  }

  function handle_submit(event) {
    event.preventDefault()
    onSearch(filters)
  }

  function handle_reset() {
    setFilters(emptyFilters)
    onSearch(emptyFilters)
  }

  return (
    <form className="order-filter" onSubmit={handle_submit} noValidate>
      <SelectField
        label="주문 상태"
        name="status"
        value={filters.status}
        onChange={handle_change}
        options={statusFilterOptions}
      />
      <InputField
        label="배송 예정일"
        name="deliveryDate"
        type="date"
        value={filters.deliveryDate}
        onChange={handle_change}
      />
      <InputField
        label="이메일"
        name="email"
        type="email"
        value={filters.email}
        onChange={handle_change}
        placeholder="customer@example.com"
      />
      <div className="order-filter__actions">
        <Button type="submit" isLoading={isSearching}>
          검색
        </Button>
        <Button variant="secondary" onClick={handle_reset} disabled={isSearching}>
          초기화
        </Button>
      </div>
    </form>
  )
}

export default OrderFilter