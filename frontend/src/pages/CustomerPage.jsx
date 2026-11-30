import { useEffect, useState } from 'react'
import { PageHeader, EmptyState, ErrorState, LoadingState } from '../components/common/index.js'
import { get_product_list } from '../api/customerApi.js'
import ProductCard from '../components/customer/ProductCard.jsx'

function CustomerPage() {
  // 0. 상태 3가지 set
  const [products, setProducts] = useState([]) // 상품 배열
  const [isLoading, setIsLoading] = useState(true) // 로딩중
  const [errorMessage, setErrorMessage] = useState('') // 에러
  // "다시 시도"를 누를 때마다 1씩 올려서 아래 effect를 다시 실행시키는 값
  const [reloadCount, setReloadCount] = useState(0)

  // 1. 상품 불러오기 (처음 열릴 때 and "다시 시도" 버튼에서 사용함 )
  // 2. 화면이 열릴 때 처음 한번만 불러오기
  //    불러오는 함수를 effect 안에 두면 set-state-in-effect 린트 경고가 나지 않아요
  useEffect(() => {
    async function load_products() {
      try {
        const productList = await get_product_list()
        setProducts(productList)
        setErrorMessage('') // 다시 시도할 때 예전 에러를 지움
      } catch (error) {
        setErrorMessage(error.message)
      } finally {
        setIsLoading(false) // 성공실패 상관없이 항상 로딩 끝을 내야 함
      }
    }
    load_products()
  }, [reloadCount])

  // "다시 시도" 버튼
  function handle_retry() {
    setIsLoading(true)
    setErrorMessage('')
    setReloadCount((count) => count + 1) // 값이 바뀌면 위 effect가 다시 실행돼요
  }

  // Step 5 임시: 클릭이 잘 전달되는지만 확인. F3에서 진짜 장바구니 담기로 바꿔요
  function handle_add_to_cart(product) {
    console.log('[담기 테스트]', product.productName)
  }

  // 3. 상태별로 보여줄 내용 고르기 (로딩 → 에러 → 빈 목록 → 목록)
  let content
  if (isLoading) {
    content = <LoadingState message="원두 상품을 불러오는 중입니다..." />
  } else if (errorMessage) {
    content = <ErrorState title="상품을 불러오지 못했습니다" message={errorMessage} onRetry={handle_retry} />
  } else if (products.length === 0) {
    content = <EmptyState title="판매 중인 원두가 없습니다." description="상품이 등록되면 이곳에 표시됩니다." />
  } else {
    content = (
      <ul className="product-grid">
        {products.map((product) => (
          <li key={product.productId}>
            <ProductCard product={product} onAddToCart={handle_add_to_cart} />
          </li>
        ))}
      </ul>
    )
  }

  return (
    <section>
      <PageHeader title="원두 상품" description="원하는 원두를 골라 이메일과 배송지만 입력하면 주문할 수 있습니다." />
      {content}
    </section>
  )
}

export default CustomerPage
