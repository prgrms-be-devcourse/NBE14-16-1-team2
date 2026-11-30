import { useState } from 'react'
import { Button, EmptyState, ErrorState, LoadingState, PageHeader } from '../components/common/index.js'
import ProductCard from '../components/product/ProductCard.jsx'
import useProductList from '../components/product/useProductList.js'
import { get_products } from '../api/productApi.js'
import CartPanel from '../components/order/CartPanel.jsx'

/**
 * 고객 화면 (/customer): 원두 상품 목록
 * - 삭제되지 않은 상품만 보인다. (서버가 걸러서 보냄)
 * - 장바구니·주문은 주문 생성 담당 작업에서 ProductCard의 action 자리에 연결한다.
 */
function CustomerPage() {
  const { products, isLoading, loadError, reload } = useProductList(get_products)

  const [cartItems, setCartItems] = useState([])

  // 담기 - 이미 있으면 수량 +1, 없으면 새 줄 추가
  function handle_add_to_cart(product) {
    setCartItems((prevItems) => {
      // 함수형 업데이트 : react가 넘겨주는 가장 최신 배열 prevItems로 계산
      const isInCart = prevItems.some((item) => item.productId === product.productId)

      if (isInCart) {
        // 새 배열이 다음 state가 됨
        return prevItems.map((item) =>
          item.productId === product.productId ? { ...item, quantity: item.quantity + 1 } : item,
        )
      }

      // 처음 담는 상품의 경우
      return [
        ...prevItems,
        {
          productId: product.productId,
          productName: product.productName,
          price: product.price,
          quantity: 1,
        },
      ]
    })
  }

  function handle_increase(productId) {
    setCartItems((prevItems) =>
      prevItems.map((item) => (item.productId === productId ? { ...item, quantity: item.quantity + 1 } : item)),
    )
  }

  function handle_decrease(productId) {
    setCartItems((prevItems) =>
      prevItems.map((item) =>
        item.productId === productId ? { ...item, quantity: Math.max(1, item.quantity - 1) } : item,
      ),
    )
  }

  // 한 줄 삭제하기
  function handle_remove(productId) {
    setCartItems((prevItems) => prevItems.filter((item) => item.productId !== productId))
  }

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
            <ProductCard
              product={product}
              action={
                <Button
                  onClick={() => handle_add_to_cart(product)}
                  aria-label={`${product.productName} 장바구니에 담기`}
                >
                  담기
                </Button>
              }
            />
          </li>
        ))}
      </ul>
    )
  }

  return (
    <section>
      <PageHeader title="원두 상품" description="원하는 원두를 골라 이메일과 배송지만 입력하면 주문할 수 있습니다." />
      {render_content()}
      <CartPanel
        cartItems={cartItems}
        onIncrease={handle_increase}
        onDecrease={handle_decrease}
        onRemove={handle_remove}
      />
    </section>
  )
}

export default CustomerPage
