import {Button} from "../common/index.js"
const ORIGIN_LABELS = {COLOMBIA : "콜롬비아", BRAZIL : "브라질", ETHIOPIA : "에티오피아", OTHER : "기타"}


/**
 * 원두 상품 카드 (Figma Shop Page의 상품 칸 1개)
 * props
 *  - product: { productId, productName, price, description, origin, imagePath }
 *  - onAddToCart: "담기" 버튼을 눌렀을 때 부를 함수 (F3에서 연결. 지금은 없어도 됨)
 */
function ProductCard({ product, onAddToCart }) {
    const { productName, price, description, origin, imagePath } = product
    // TODO(Step 4): 가격을 "5,000원" 형식 문자열로 만들기
    const krprice = `${price.toLocaleString("ko-KR")}원`;
    const originLabel = ORIGIN_LABELS[origin] ?? origin // 표에 없는 코드가 오면 그냥 그대로 보여줌
    
    function handle_add_click(){onAddToCart?.(product)}

    return (
    <article className="product-card">
        {imagePath ? (
        <img className="product-card__image" src={imagePath} alt={productName} /> 
        ) : (
        <div className="product-card__image product-card__image--empty" aria-hidden="true" /> // null이면 회색자리로 표시 
        )}
        <div className="product-card__body">
        <h2 className="product-card__name text-break">{productName}</h2>
        <p className = "product-card__meta">
            <span className = "product-card__origin">{originLabel}</span>
            <span className = "product-card__price">{krprice}</span>
        </p>
        {description && <p className = "product-card__description text-break">{description}</p>}
        <Button className="product-card__add" onClick = {handle_add_click} aria-label={`${productName} 장바구니에 담기`}>담기</Button>
        </div>
    </article>
    )
    }

export default ProductCard