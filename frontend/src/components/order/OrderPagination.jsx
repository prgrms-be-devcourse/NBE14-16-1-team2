import { Button } from '../common/index.js'

const visiblePageCount = 5 // 번호 버튼은 최대 5개만 보여 준다

/**
 * 주문 목록 페이지 이동 버튼: [이전] 1 2 3 4 5 [다음]
 * - page는 0부터 시작하지만 화면에는 1부터 보여 준다.
 * - 현재 페이지가 가운데쯤 오도록 번호 5개를 고른다.
 */
function OrderPagination({ page, totalPages, onChange, disabled }) {
  if (totalPages <= 1) {
    return null
  }

  let startPage = Math.max(0, page - Math.floor(visiblePageCount / 2))
  const endPage = Math.min(totalPages - 1, startPage + visiblePageCount - 1)
  startPage = Math.max(0, endPage - visiblePageCount + 1)

  const pageNumbers = []
  for (let pageNumber = startPage; pageNumber <= endPage; pageNumber += 1) {
    pageNumbers.push(pageNumber)
  }

  return (
    <nav className="order-pagination" aria-label="주문 목록 페이지">
      <Button variant="secondary" onClick={() => onChange(page - 1)} disabled={disabled || page === 0}>
        이전
      </Button>
      {pageNumbers.map((pageNumber) => (
        <Button
          key={pageNumber}
          variant={pageNumber === page ? 'primary' : 'secondary'}
          onClick={() => onChange(pageNumber)}
          disabled={disabled}
          aria-current={pageNumber === page ? 'page' : undefined}
          aria-label={`${pageNumber + 1} 페이지`}
        >
          {pageNumber + 1}
        </Button>
      ))}
      <Button
        variant="secondary"
        onClick={() => onChange(page + 1)}
        disabled={disabled || page >= totalPages - 1}
      >
        다음
      </Button>
    </nav>
  )
}

export default OrderPagination