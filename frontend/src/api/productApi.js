/*
 * 상품 API 요청 모듈 (README 7-6)
 * - 고객 조회는 request_api(토큰 없음), 관리자 요청은 request_admin(Bearer 토큰 자동 첨부, 401 처리)을 쓴다.
 * - 실패하면 apiClient.js의 ApiError를 그대로 던진다. 화면에서 error.message로 안내한다.
 */
import { request_admin } from './adminApi.js'
import { request_api } from './apiClient.js'

const productsPath = '/api/products'
const adminProductsPath = '/api/admin/products'

/** 원산지 선택지. 값은 백엔드 Origin enum과 같아야 한다. */
export const originOptions = [
  { value: 'COLOMBIA', label: '콜롬비아' },
  { value: 'BRAZIL', label: '브라질' },
  { value: 'ETHIOPIA', label: '에티오피아' },
  { value: 'OTHER', label: '기타' },
]

/** 원산지 값(COLOMBIA)을 화면 문구(콜롬비아)로 바꾼다. 모르는 값은 그대로 보여 준다. */
export function get_origin_label(origin) {
  return originOptions.find((option) => option.value === origin)?.label ?? origin
}

/** 가격을 "5,000원" 형식으로 바꾼다. */
export function format_price(price) {
  return `${Number(price).toLocaleString('ko-KR')}원`
}

// ===== 고객 =====

/** 고객 상품 목록 (삭제 상품 제외, 상품 ID 오름차순) */
export function get_products() {
  return request_api(productsPath)
}

// ===== 관리자 =====

/** 관리자 상품 목록 (삭제 상품 포함) */
export function get_admin_products() {
  return request_admin(adminProductsPath)
}

/** 상품 등록. productForm: { productName, price, description, origin, imagePath } */
export function create_product(productForm) {
  return request_admin(adminProductsPath, { method: 'POST', body: productForm })
}

/** 상품 수정 (전체 교체) */
export function update_product(productId, productForm) {
  return request_admin(`${adminProductsPath}/${productId}`, { method: 'PUT', body: productForm })
}

/** 상품 논리 삭제 (204, 응답 본문 없음) */
export function delete_product(productId) {
  return request_admin(`${adminProductsPath}/${productId}`, { method: 'DELETE' })
}
