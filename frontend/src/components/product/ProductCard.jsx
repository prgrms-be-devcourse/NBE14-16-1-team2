import { useState } from 'react'
import { format_price, get_origin_label } from '../../api/productApi.js'

/**
 * 고객 상품 카드 (이미지·원산지·상품명·설명·가격)
 * - imagePath가 없거나 이미지를 불러오지 못하면 회색 자리 표시를 보여 준다.
 * - action에는 장바구니 담기 버튼 등을 넣는다. (장바구니는 주문 생성 담당 작업에서 연결)
 */
function ProductCard({ product, action }) {
  const [hasImageError, setHasImageError] = useState(false)
  const showImage = Boolean(product.imagePath) && !hasImageError

  return (
    <article className="product-card">
      <div className="product-card__image">
        {showImage ? (
          <img src={product.imagePath} alt={product.productName} loading="lazy" onError={() => setHasImageError(true)} />
        ) : (
          <span className="product-card__image-placeholder" aria-hidden="true">
            이미지 준비 중
          </span>
        )}
      </div>
      <div className="product-card__body">
        <p className="product-card__origin">{get_origin_label(product.origin)}</p>
        <h2 className="product-card__name text-break">{product.productName}</h2>
        {product.description && <p className="product-card__description text-break">{product.description}</p>}
        <p className="product-card__price">{format_price(product.price)}</p>
        {action && <div className="product-card__action">{action}</div>}
      </div>
    </article>
  )
}

export default ProductCard
