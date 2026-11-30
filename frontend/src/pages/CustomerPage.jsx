import { EmptyState, ErrorState, LoadingState, PageHeader } from '../components/common/index.js'
import ProductCard from '../components/product/ProductCard.jsx'
import useProductList from '../components/product/useProductList.js'
import { get_products } from '../api/productApi.js'

/**
 * 고객 화면 (/customer): 원두 상품 목록
 * - 삭제되지 않은 상품만 보인다. (서버가 걸러서 보냄)
 * - 장바구니·주문은 주문 생성 담당 작업에서 ProductCard의 action 자리에 연결한다.
 */
function CustomerPage() {
  const { products, isLoading, loadError, reload } = useProductList(get_products)

  function render_content() {
    if (loadError) {
      return (
        <ErrorState title="상품 목록을 불러오지 못했습니다" message={loadError} onRetry={reload} isRetrying={isLoading} />
      )
    }
    if (isLoading && products.length === 0) {
      return <LoadingState message="상품 목록을 불러오는 중입니다…" />
    }
    if (products.length === 0) {
      return <EmptyState title="판매 중인 원두가 없습니다" description="곧 새로운 원두로 찾아올게요." />
    }
    return (
      <ul className="product-grid">
        {products.map((product) => (
          <li key={product.productId}>
            <ProductCard product={product} />
          </li>
        ))}
      </ul>
    )
  }

  return (
    <section>
      <PageHeader title="원두 상품" description="원하는 원두를 골라 이메일과 배송지만 입력하면 주문할 수 있습니다." />
      {render_content()}
    </section>
  )
}

export default CustomerPage
