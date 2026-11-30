import { useCallback, useEffect, useState } from 'react'
import { get_admin_orders } from '../../api/orderApi.js'

/**
 * 관리자 주문 목록 불러오기 (검색 조건 포함)
 * - search(filters): 검색 조건을 바꿔서 다시 불러온다.
 * - reload(): 같은 조건으로 다시 불러온다. (다시 시도 버튼, 취소·삭제·수정 후)
 * - 화면을 벗어나거나 조건이 바뀐 뒤 늦게 도착한 응답은 무시한다.
 * - 401(kind 'unauthorized')은 로그인 화면으로 이동 중이므로 오류로 표시하지 않는다.
 */
function useOrderList() {
  const [orders, setOrders] = useState([])
  const [filters, setFilters] = useState({})
  const [isLoading, setIsLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const [reloadCount, setReloadCount] = useState(0)

  useEffect(() => {
    let isIgnored = false
    get_admin_orders(filters)
      .then((loadedOrders) => {
        if (!isIgnored) {
          setOrders(loadedOrders ?? [])
          setLoadError('')
        }
      })
      .catch((error) => {
        if (!isIgnored && error?.kind !== 'unauthorized') {
          setLoadError(error?.message ?? '주문 목록을 불러오지 못했습니다.')
        }
      })
      .finally(() => {
        if (!isIgnored) {
          setIsLoading(false)
        }
      })
    return () => {
      isIgnored = true
    }
  }, [filters, reloadCount])

  const search = useCallback((nextFilters) => {
    setIsLoading(true)
    setFilters({ ...nextFilters })
  }, [])

  const reload = useCallback(() => {
    setIsLoading(true)
    setReloadCount((previousCount) => previousCount + 1)
  }, [])

  return { orders, isLoading, loadError, search, reload }
}

export default useOrderList