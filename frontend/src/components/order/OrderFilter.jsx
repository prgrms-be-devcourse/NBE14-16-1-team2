import { useState } from 'react'
import { Button, InputField, SelectField } from '../common/index.js'
import { orderStatusOptions } from '../../api/orderApi.js'

const emptyFilters = { status: '', email: '', address: '', deliveryDateFrom: '', deliveryDateTo: '' }
const statusFilterOptions = [{ value: '', label: '전체' }, ...orderStatusOptions]

/**
 * 관리자 주문 검색 조건
 * - 주문 상태, 이메일 일부, 주소 일부, 배송 예정일 기간(시작~끝, 한쪽만 넣어도 됨)
 * - 이메일·주소는 일부만 입력해도 찾는다. (대소문자 구분 없음)
 * - 입력하는 동안은 이 컴포넌트 안에만 들고 있다가, "검색"을 누르면 onSearch로 넘긴다.
 */
function OrderFilter({ onSearch, isSearching }) {
  const [filters, setFilters] = useState(emptyFilters)
  const [dateError, setDateError] = useState('')

  function handle_change(event) {
    const { name, value } = event.target
    setFilters((previousFilters) => ({ ...previousFilters, [name]: value }))
    if (name === 'deliveryDateFrom' || name === 'deliveryDateTo') {
      setDateError('')
    }
  }

  function handle_submit(event) {
    event.preventDefault()
    // 서버도 막지만, 화면에서 먼저 알려 준다
    if (filters.deliveryDateFrom && filters.deliveryDateTo && filters.deliveryDateFrom > filters.deliveryDateTo) {
      setDateError('끝 날짜가 시작 날짜보다 빠릅니다.')
      return
    }
    onSearch(filters)
  }

  function handle_reset() {
    setFilters(emptyFilters)
    setDateError('')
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
        label="이메일"
        name="email"
        value={filters.email}
        onChange={handle_change}
        placeholder="일부만 입력해도 됩니다"
      />
      <InputField
        label="주소"
        name="address"
        value={filters.address}
        onChange={handle_change}
        placeholder="예: 마포구"
      />
      <InputField
        label="배송 예정일 (시작)"
        name="deliveryDateFrom"
        type="date"
        value={filters.deliveryDateFrom}
        onChange={handle_change}
      />
      <InputField
        label="배송 예정일 (끝)"
        name="deliveryDateTo"
        type="date"
        value={filters.deliveryDateTo}
        onChange={handle_change}
        error={dateError}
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