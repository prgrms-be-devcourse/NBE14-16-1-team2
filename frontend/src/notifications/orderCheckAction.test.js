import assert from 'node:assert/strict'
import { test } from 'node:test'
import { decide_order_check_action, is_admin_screen } from './orderCheckAction.js'

test('관리자 화면에서 열린 창이 없으면 바로 이동한다', () => {
  assert.equal(decide_order_check_action({ pathname: '/admin/products', hasOpenDialog: false }), 'navigate')
  assert.equal(decide_order_check_action({ pathname: '/admin/orders', hasOpenDialog: false }), 'navigate')
})

test('고객 화면에서는 장바구니·작성 중인 주문 보호를 위해 이동 전에 확인한다', () => {
  assert.equal(decide_order_check_action({ pathname: '/customer', hasOpenDialog: false }), 'confirm')
  assert.equal(decide_order_check_action({ pathname: '/', hasOpenDialog: false }), 'confirm')
  assert.equal(decide_order_check_action({ pathname: '/administrator', hasOpenDialog: false }), 'confirm')
})

test('어느 화면이든 모달이 열려 있으면 이동하지 않고 안내한다', () => {
  assert.equal(decide_order_check_action({ pathname: '/admin/orders', hasOpenDialog: true }), 'blocked')
  assert.equal(decide_order_check_action({ pathname: '/customer', hasOpenDialog: true }), 'blocked')
})

test('관리자 로그인 화면은 관리자 업무 화면으로 보지 않는다', () => {
  assert.equal(is_admin_screen('/admin/login'), false)
  assert.equal(is_admin_screen('/admin'), true)
  assert.equal(is_admin_screen('/admin/orders'), true)
  assert.equal(is_admin_screen(undefined), false)
})
