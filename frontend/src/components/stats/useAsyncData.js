import { useCallback, useEffect, useState } from 'react'

/**
 * 통계 화면용 데이터 불러오기 (기간·연도가 바뀌면 다시 불러온다)
 * - load_data: Promise를 돌려주는 함수. 기간·연도가 바뀌면 새 함수를 넘긴다. (useCallback으로 감싸서)
 * - reload(): 같은 조건으로 다시 불러온다. (다시 시도 버튼)
 * - 조건이 바뀐 뒤 늦게 도착한 응답은 무시한다.
 * - 관리자 요청의 401(kind 'unauthorized')은 로그인 화면으로 이동 중이므로 오류로 표시하지 않는다.
 */
function useAsyncData(load_data, fallbackMessage) {
  const [data, setData] = useState(null)
  const [isLoading, setIsLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const [reloadCount, setReloadCount] = useState(0)
  // 함수를 state에 담으므로 () => 로 감싼다. (그냥 넘기면 React가 초기화·갱신 함수로 실행한다)
  const [loadedFor, setLoadedFor] = useState(() => load_data)

  // 조건(load_data)이 바뀌면 렌더링 중에 로딩 상태로 바꾼다. (effect 안에서 바로 setState 하지 않기 위해)
  if (loadedFor !== load_data) {
    setLoadedFor(() => load_data)
    setIsLoading(true)
  }

  useEffect(() => {
    let isIgnored = false
    load_data()
      .then((loadedData) => {
        if (!isIgnored) {
          setData(loadedData)
          setLoadError('')
        }
      })
      .catch((error) => {
        if (!isIgnored && error?.kind !== 'unauthorized') {
          setLoadError(error?.message ?? fallbackMessage)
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
  }, [load_data, reloadCount, fallbackMessage])

  const reload = useCallback(() => {
    setIsLoading(true)
    setReloadCount((previousCount) => previousCount + 1)
  }, [])

  return { data, isLoading, loadError, reload }
}

export default useAsyncData
