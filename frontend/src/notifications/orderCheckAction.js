/**
 * 알림의 "주문 확인"을 눌렀을 때 할 일을 정한다. (React·DOM에 의존하지 않아 node --test로 테스트)
 * - 'blocked': 모달(수정 폼·확인 창 등)이 열려 있음 → 이동하지 않고 "창을 먼저 닫아 달라"고 안내
 * - 'confirm': 관리자 화면 밖(고객 화면 등)에 있음 → 장바구니·작성 중인 주문이 사라질 수 있으니 이동 전에 확인
 * - 'navigate': 관리자 화면이고 열린 창이 없음 → 바로 관리자 주문 화면으로 이동
 * 알림을 받은 것만으로는 이동하지 않는다. 이 판단은 사용자가 버튼을 눌렀을 때만 한다.
 */
export function decide_order_check_action({ pathname, hasOpenDialog }) {
  if (hasOpenDialog) {
    return 'blocked'
  }
  if (!is_admin_screen(pathname)) {
    return 'confirm'
  }
  return 'navigate'
}

/** /admin 또는 /admin/... (로그인 화면 제외) */
export function is_admin_screen(pathname) {
  const path = String(pathname ?? '')
  const isAdminPath = path === '/admin' || path.startsWith('/admin/')
  return isAdminPath && path !== '/admin/login' && !path.startsWith('/admin/login/')
}
