import { useCallback, useEffect, useState } from 'react'
import { get_admin_orders } from '../../api/orderApi.js'

const emptyPageInfo = { page: 0, size: 0, totalElements: 0, totalPages: 0 }

/**
 * 관리자 주문 목록 불러오기 (검색 조건 + 페이지)
 * - search(filters): 검색 조건을 바꾸고 첫 페이지부터 다시 불러온다.
 * - go_to_page(page): 같은 조건으로 다른 페이지를 불러온다. (0부터 시작)
 * - reload(): 같은 조건·같은 페이지로 다시 불러온다. (다시 시도 버튼, 취소·삭제·수정 후)
 * - 삭제로 현재 페이지가 비면 마지막 페이지로 옮긴다.
 * - 화면을 벗어나거나 조건이 바뀐 뒤 늦게 도착한 응답은 무시한다.
 * - 401(kind 'unauthorized')은 로그인 화면으로 이동 중이므로 오류로 표시하지 않는다.
 */
function useOrderList() {
  const [orders, setOrders] = useState([])
  const [pageInfo, setPageInfo] = useState(emptyPageInfo)
  const [filters, setFilters] = useState({})
  const [page, setPage] = useState(0)
  const [isLoading, setIsLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const [reloadCount, setReloadCount] = useState(0)

  useEffect(() => {
    let isIgnored = false
    get_admin_orders(filters, page)
      .then((pageData) => {
        if (isIgnored) {
          return
        }
        const content = pageData?.content ?? []
        // 마지막 페이지의 주문을 모두 지운 경우: 실제 마지막 페이지로 옮긴다 (그 페이지를 다시 불러옴)
        if (content.length === 0 && page > 0 && pageData.totalPages > 0) {
          setPage(pageData.totalPages - 1)
          return
        }
        setOrders(content)
        setPageInfo({
          page: pageData.page,
          size: pageData.size,
          totalElements: pageData.totalElements,
          totalPages: pageData.totalPages,
        })
        setLoadError('')
        setIsLoading(false)
      })
      .catch((error) => {
        if (isIgnored) {
          return
        }
        if (error?.kind !== 'unauthorized') {
          setLoadError(error?.message ?? '주문 목록을 불러오지 못했습니다.')
        }
        setIsLoading(false)
      })
    return () => {
      isIgnored = true
    }
  }, [filters, page, reloadCount])

  const search = useCallback((nextFilters) => {
    setIsLoading(true)
    setFilters({ ...nextFilters })
    setPage(0)
  }, [])

  const go_to_page = useCallback((nextPage) => {
    setIsLoading(true)
    setPage(nextPage)
  }, [])

  const reload = useCallback(() => {
    setIsLoading(true)
    setReloadCount((previousCount) => previousCount + 1)
  }, [])

  return { orders, pageInfo, isLoading, loadError, search, go_to_page, reload }
}

export default useOrderList