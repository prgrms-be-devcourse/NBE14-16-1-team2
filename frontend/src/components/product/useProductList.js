import { useCallback, useEffect, useState } from 'react'

/**
 * 상품 목록 불러오기 (고객·관리자 화면 공통)
 * - fetch_products: 목록을 돌려주는 함수 (get_products, get_admin_products)
 * - reload(): 목록을 다시 불러온다. (다시 시도 버튼, 등록·수정·삭제 후)
 * - 화면을 벗어난 뒤 늦게 도착한 응답은 무시한다.
 * - 관리자 요청의 401(kind 'unauthorized')은 로그인 화면으로 이동 중이므로 오류로 표시하지 않는다.
 */
function useProductList(fetch_products) {
  const [products, setProducts] = useState([])
  const [isLoading, setIsLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const [reloadCount, setReloadCount] = useState(0)

  useEffect(() => {
    let isIgnored = false
    fetch_products()
      .then((loadedProducts) => {
        if (!isIgnored) {
          setProducts(loadedProducts ?? [])
          setLoadError('')
        }
      })
      .catch((error) => {
        if (!isIgnored && error?.kind !== 'unauthorized') {
          setLoadError(error?.message ?? '상품 목록을 불러오지 못했습니다.')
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
  }, [fetch_products, reloadCount])

  const reload = useCallback(() => {
    setIsLoading(true)
    setReloadCount((previousCount) => previousCount + 1)
  }, [])

  return { products, isLoading, loadError, reload }
}

export default useProductList
