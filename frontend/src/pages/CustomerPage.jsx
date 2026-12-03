import { useState } from 'react'
import { Button, EmptyState, ErrorState, LoadingState, PageHeader } from '../components/common/index.js'
import ProductCard from '../components/product/ProductCard.jsx'
import useProductList from '../components/product/useProductList.js'
import { get_products } from '../api/productApi.js'
import { create_order } from '../api/customerApi.js'
import CartPanel from '../components/order/CartPanel.jsx'
import CustomerOrderForm from '../components/order/CustomerOrderForm.jsx'
import OrderResult from '../components/order/OrderResult.jsx'
import { maxOrderQuantity } from '../components/order/orderQuantity.js'

/**
 * 고객 화면 (/customer): 원두 상품 목록 · 장바구니 · 주문
 * - 삭제되지 않은 상품만 보인다. (서버가 걸러서 보냄)
 * - 장바구니는 이 페이지의 state로만 관리한다. (README: 장바구니는 프론트 state, /api/orders는 주문 생성만)
 * - 주문에 성공하면 결과 안내를 보여 주고 장바구니를 비운다.
 */
function CustomerPage() {
  const { products, isLoading, loadError, reload } = useProductList(get_products)

  const [cart, setCart] = useState({ items: [], warningProductId: null })
  const cartItems = cart.items
  const [orderResult, setOrderResult] = useState(null) // 마지막 주문 응답 (없으면 null)

  // 담기 - 이미 있으면 수량 +1, 없으면 새 줄 추가
  function handle_add_to_cart(product) {
    setCart((previous) => {
      const prevItems = previous.items
      // 함수형 업데이트 : react가 넘겨주는 가장 최신 배열 prevItems로 계산
      const isInCart = prevItems.some((item) => item.productId === product.productId)

      if (isInCart) {
        if (prevItems.find((item) => item.productId === product.productId).quantity >= maxOrderQuantity) {
          return { ...previous, warningProductId: product.productId }
        }
        // 새 배열이 다음 state가 됨
        return { ...previous, items: prevItems.map((item) =>
          item.productId === product.productId
            ? { ...item, quantity: Math.min(maxOrderQuantity, item.quantity + 1) }
            : item,
        ) }
      }

      // 처음 담는 상품의 경우
      return { ...previous, items: [
        ...prevItems,
        {
          productId: product.productId,
          productName: product.productName,
          price: product.price,
          quantity: 1,
        },
      ] }
    })
  }

  function handle_increase(productId) {
    setCart((previous) => {
      if (previous.items.find((item) => item.productId === productId)?.quantity >= maxOrderQuantity) {
        return { ...previous, warningProductId: productId }
      }
      return { ...previous, items: previous.items.map((item) =>
        item.productId === productId ? { ...item, quantity: Math.min(maxOrderQuantity, item.quantity + 1) } : item,
      ) }
    })
  }

  function handle_decrease(productId) {
    setCart((previous) => ({
      warningProductId: previous.warningProductId === productId ? null : previous.warningProductId,
      items: previous.items.map((item) =>
        item.productId === productId ? { ...item, quantity: Math.max(1, item.quantity - 1) } : item,
      ),
    }))
  }

  function handle_quantity_change(productId, quantity) {
    if (!Number.isFinite(quantity) || quantity > maxOrderQuantity) {
      setCart((previous) => ({
        ...previous,
        warningProductId: productId,
        items: previous.items.map((item) =>
          item.productId === productId ? { ...item, quantity: maxOrderQuantity } : item,
        ),
      }))
      return
    }
    if (!Number.isInteger(quantity) || quantity < 1) return
    setCart((previous) => ({
      warningProductId: previous.warningProductId === productId ? null : previous.warningProductId,
      items: previous.items.map((item) =>
        item.productId === productId ? { ...item, quantity } : item,
      ),
    }))
  }

  // 한 줄 삭제하기
  function handle_remove(productId) {
    setCart((previous) => ({
      warningProductId: previous.warningProductId === productId ? null : previous.warningProductId,
      items: previous.items.filter((item) => item.productId !== productId),
    }))
  }

  // 주문 제출: 폼 값 + 장바구니를 합쳐서 POST /api/orders
  // 실패하면 ApiError를 그대로 던진다 → CustomerOrderForm이 받아서 폼 안에 오류 문구를 보여 준다
  async function handle_submit_order(formValues) {
    const orderRequest = {
      ...formValues,
      items: cartItems.map((item) => ({ productId: item.productId, quantity: item.quantity })),
    }
    let createdOrder
    try {
      createdOrder = await create_order(orderRequest)
    } catch (error) {
      // 담아 둔 사이에 관리자가 상품을 삭제한 경우: 서버 문구(productId=…) 대신 고객용 안내로 바꾸고 목록을 새로 불러온다
      if (error?.code === 'PRODUCT_NOT_FOUND') {
        reload()
        throw new Error('장바구니에 판매가 끝난 원두가 있습니다. 해당 상품을 장바구니에서 삭제한 뒤 다시 주문해 주세요.')
      }
      throw error
    }
    setOrderResult(createdOrder)
    setCart({ items: [], warningProductId: null }) // 주문이 끝났으니 장바구니를 비운다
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
      {/* 2단 배치: 왼쪽 상품 목록, 오른쪽 주문 결과·장바구니·주문 폼 (좁은 화면에서는 세로) */}
      <div className="customer-shop">
        <div className="customer-shop__products">{render_content()}</div>
        <div className="customer-shop__sidebar">
          {orderResult && <OrderResult order={orderResult} onClose={() => setOrderResult(null)} />}
          <CartPanel
            cartItems={cartItems}
            warningProductId={cart.warningProductId}
            onQuantityChange={handle_quantity_change}
            onIncrease={handle_increase}
            onDecrease={handle_decrease}
            onRemove={handle_remove}
          />
          <CustomerOrderForm isCartEmpty={cartItems.length === 0} onSubmitOrder={handle_submit_order} />
        </div>
      </div>
    </section>
  )
}

export default CustomerPage
