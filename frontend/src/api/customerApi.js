/*
 * 고객 API 요청 모듈
 * - 고객 API(/api/products, /api/orders)는 인증이 필요 없어서 Authorization 헤더를 붙이지 않는다.
 * - 실패하면 ApiError를 그대로 던진다. (화면에서 error.message로 보여주기)
 *
 * 사용 예 (고객 화면에서):
 *   import { create_order, get_product_list } from '../api/customerApi.js'
 *
 *   const products = await get_product_list()
 *   const order = await create_order({
 *     email: 'customer@example.com',
 *     address: '서울시 강남구 테헤란로 1',
 *     zipcode: '06234',
 *     items: [{ productId: 1, quantity: 2 }],
 *   })
 *   if (order.merged) { ... } // 기존 주문에 합쳐졌을 때 안내
 *
 *   catch (error) {
 *     setErrorMessage(error.message) // ApiError: 서버 메시지 또는 연결 실패 안내
 *   }
 */

import { request_api } from './apiClient.js'

/**
 * 원두 상품 목록 조회 (삭제된 상품은 서버가 빼고 준다)
 * 성공: 상품 배열 [{ productId, productName, price, description, origin, imagePath }, ...]
 */
export async function get_product_list() {
  return request_api('/api/products')
}

/**
 * 주문 생성. 같은 이메일·배송일·주소의 주문이 있으면 서버가 합친다(merged: true).
 * @param orderRequest { email, address, zipcode, items: [{ productId, quantity }] }
 * 성공: { orderId, email, address, zipcode, orderedAt, deliveryDate, status, merged, totalPrice, items }
 */
export async function create_order(orderRequest) {
  return request_api('/api/orders', { method: 'POST', body: orderRequest })
}

