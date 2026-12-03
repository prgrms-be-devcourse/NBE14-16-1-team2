// TODO(Step 4): 공통 Button, 가격 포맷 함수 import
import {Button, EmptyState} from '../common/index.js'
import { format_price } from '../../api/productApi.js'
import { maxOrderQuantity } from './orderQuantity.js'
import { useState } from 'react'

function QuantityInput({ item, onQuantityChange, hasWarning }) {
  const [draft, setDraft] = useState(null)
  const warningId = `quantity-warning-${item.productId}`

  return (
    <input
      className="cart-item__quantity-value"
      type="text"
      inputMode="numeric"
      aria-label={`${item.productName} 수량`}
      aria-describedby={hasWarning ? warningId : undefined}
      value={draft ?? item.quantity}
      onChange={(event) => {
        const value = event.target.value
        if (!/^\d*$/.test(value)) return
        // 입력 중에는 비워 둘 수 있지만 실제 주문 수량은 마지막 유효값을 유지한다.
        if (value === '' || Number(value) === 0) {
          setDraft(value)
          return
        }
        setDraft(null)
        onQuantityChange(item.productId, Number(value))
      }}
      onBlur={() => setDraft(null)}
      onKeyDown={(event) => {
        if (event.key === 'Enter') {
          event.preventDefault()
          event.currentTarget.blur()
        }
      }}
    />
  )
}

/**
 * 장바구니 (Figma "Cart 2")
 * props
 *  - cartItems: [{ productId, productName, price, quantity }]
 *  - onIncrease(productId): 수량 +1
 *  - onDecrease(productId): 수량 -1 (1 아래로는 안 내려감)
 *  - onRemove(productId): 줄 삭제
 */
function CartPanel( { cartItems, warningProductId, onIncrease, onDecrease, onRemove, onQuantityChange} ) {
  // 렌더링할 때마다 cartItems에서 다시 계산함
  const totalQuantity = cartItems.reduce((sum, item) => sum + item.quantity, 0)
  const totalPrice = cartItems.reduce((sum, item) => sum + item.price * item.quantity, 0)
    
  // 비어 있으면 안내 문구만 보여주고 끝내기
    if(cartItems.length === 0) 
        return (
        <aside className="cart-panel" aria-labelledby="cart-title">
        <h2 id="cart-title" className="cart-panel__title">
          장바구니
        </h2>
        <EmptyState title="장바구니가 비어 있습니다" description="원하는 원두의 담기 버튼을 눌러 주세요." />
      </aside>
        )
  return (
    <aside className="cart-panel" aria-labelledby="cart-title">
      <h2 id="cart-title" className="cart-panel__title">
        장바구니 <span className="cart-panel__count">({totalQuantity}개)</span>
      </h2>

      <ul className="cart-panel__list">
        {cartItems.map((item) => (
          <li key={item.productId} className="cart-item">
            <p className="cart-item__name text-break">{item.productName}</p>

            <div className="cart-item__quantity">
              <Button
                variant="secondary"
                onClick={() => onDecrease(item.productId)}
                disabled={item.quantity <= 1}
                aria-label={`${item.productName} 수량 줄이기`}
              >
                −
              </Button>
              <QuantityInput
                item={item}
                onQuantityChange={onQuantityChange}
                hasWarning={warningProductId === item.productId}
              />
              <Button
                variant="secondary"
                onClick={() => onIncrease(item.productId)}
                aria-label={`${item.productName} 수량 늘리기`}
              >
                +
              </Button>
            </div>

            {warningProductId === item.productId && (
              <p id={`quantity-warning-${item.productId}`} className="cart-item__warning" role="alert">
                ⚠ 상품별 최대 {maxOrderQuantity}개까지 담을 수 있습니다.
              </p>
            )}

            <p className="cart-item__price">{format_price(item.price * item.quantity)}</p>

            <Button
              variant="danger"
              className="cart-item__remove"
              onClick={() => onRemove(item.productId)}
              aria-label={`${item.productName} 장바구니에서 삭제`}
            >
              삭제
            </Button>
          </li>
        ))}
      </ul>

      <p className="cart-panel__total">
        <span>합계</span>
        <strong>{format_price(totalPrice)}</strong>
      </p>
    </aside>
  )
}

export default CartPanel
