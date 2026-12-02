import { useState } from 'react'
import {
  Button,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  LoadingState,
  PageHeader,
} from '../../components/common/index.js'
import ProductFormModal from '../../components/product/ProductFormModal.jsx'
import useProductList from '../../components/product/useProductList.js'
import {
  create_product,
  delete_product,
  format_price,
  get_admin_products,
  get_origin_label,
  update_product,
} from '../../api/productApi.js'

// "2026-11-27T14:21:51.123" → "2026-11-27 14:21"
function format_date_time(dateTime) {
  if (!dateTime) {
    return '-'
  }
  return String(dateTime).slice(0, 16).replace('T', ' ')
}

/**
 * 관리자 상품 관리 화면 (/admin/products)
 * - 목록에는 삭제된 상품도 "삭제됨"으로 보인다. 삭제된 상품은 수정·삭제할 수 없다. (서버도 404)
 * - 등록·수정·삭제가 끝나면 목록을 서버에서 다시 불러온다.
 * - 401은 request_admin이 로그인 화면으로 보내므로 화면에서 따로 표시하지 않는다.
 */
function AdminProductsPage() {
  const { products, isLoading, loadError, reload } = useProductList(get_admin_products)
  const [notice, setNotice] = useState('')
  const [actionError, setActionError] = useState('')

  // 등록·수정 모달: null이면 닫힘, { product: null }이면 등록, { product }이면 수정
  const [formTarget, setFormTarget] = useState(null)
  const [formKey, setFormKey] = useState(0)

  const [deleteTarget, setDeleteTarget] = useState(null)
  const [isDeleting, setIsDeleting] = useState(false)

  function open_form(product) {
    setNotice('')
    setActionError('')
    setFormKey((previousKey) => previousKey + 1)
    setFormTarget({ product })
  }

  async function handle_form_submit(requestBody) {
    const editingProduct = formTarget?.product
    if (editingProduct) {
      await update_product(editingProduct.productId, requestBody)
      setNotice(`"${requestBody.productName}" 상품을 수정했습니다.`)
    } else {
      await create_product(requestBody)
      setNotice(`"${requestBody.productName}" 상품을 등록했습니다.`)
    }
    setFormTarget(null)
    reload()
  }

  function open_delete_dialog(product) {
    setNotice('')
    setActionError('')
    setDeleteTarget(product)
  }

  async function handle_delete_confirm() {
    if (!deleteTarget || isDeleting) {
      return
    }
    setIsDeleting(true)
    try {
      await delete_product(deleteTarget.productId)
      setNotice(`"${deleteTarget.productName}" 상품을 삭제했습니다.`)
    } catch (error) {
      if (error?.kind !== 'unauthorized') {
        setActionError(error?.message ?? '상품을 삭제하지 못했습니다.')
      }
    } finally {
      setIsDeleting(false)
      setDeleteTarget(null)
    }
    reload()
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
      return (
        <EmptyState
          title="등록된 상품이 없습니다"
          description="첫 원두 상품을 등록해 보세요."
          action={<Button onClick={() => open_form(null)}>상품 등록</Button>}
        />
      )
    }

    return (
      <div className="admin-table-wrap">
        <table className="admin-table">
          <caption className="visually-hidden">상품 목록 (삭제된 상품 포함)</caption>
          <thead>
            <tr>
              <th scope="col">ID</th>
              <th scope="col">상품명</th>
              <th scope="col">원산지</th>
              <th scope="col" className="admin-table__number">
                가격
              </th>
              <th scope="col">상태</th>
              <th scope="col">수정일</th>
              <th scope="col">관리</th>
            </tr>
          </thead>
          <tbody>
            {products.map((product) => (
              <tr key={product.productId} className={product.isDeleted ? 'admin-table__row--deleted' : undefined}>
                <td>{product.productId}</td>
                <td className="admin-table__name text-break">{product.productName}</td>
                <td>{get_origin_label(product.origin)}</td>
                <td className="admin-table__number">{format_price(product.price)}</td>
                <td>
                  {product.isDeleted ? (
                    <span className="status-badge status-badge--deleted">삭제됨</span>
                  ) : (
                    <span className="status-badge">판매 중</span>
                  )}
                </td>
                <td>{format_date_time(product.updatedAt)}</td>
                <td>
                  {product.isDeleted ? (
                    <span className="admin-table__muted">변경 불가</span>
                  ) : (
                    <div className="admin-table__actions">
                      <Button
                        variant="secondary"
                        onClick={() => open_form(product)}
                        aria-label={`${product.productName} 수정`}
                      >
                        수정
                      </Button>
                      <Button
                        variant="danger"
                        onClick={() => open_delete_dialog(product)}
                        aria-label={`${product.productName} 삭제`}
                      >
                        삭제
                      </Button>
                    </div>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    )
  }

  return (
    <section>
      <PageHeader
        title="상품 관리"
        description="원두 상품을 등록·수정·삭제합니다. 삭제한 상품은 고객 화면에서 숨겨지고 여기에는 삭제됨으로 남습니다."
        actions={<Button onClick={() => open_form(null)}>상품 등록</Button>}
      />

      {notice && (
        <p className="form-notice admin-products__message" role="status">
          {notice}
        </p>
      )}
      {actionError && (
        <p className="form-alert admin-products__message" role="alert">
          <span className="form-alert__icon" aria-hidden="true">
            !
          </span>
          <span>
            <span className="visually-hidden">오류: </span>
            {actionError}
          </span>
        </p>
      )}

      {render_content()}

      {formTarget && (
        <ProductFormModal
          key={formKey}
          isOpen
          product={formTarget.product}
          onSubmit={handle_form_submit}
          onClose={() => setFormTarget(null)}
        />
      )}

      <ConfirmDialog
        isOpen={Boolean(deleteTarget)}
        title="상품을 삭제할까요?"
        message={
          deleteTarget
            ? `"${deleteTarget.productName}" 상품은 고객 화면에서 더 이상 보이지 않습니다. 이미 들어온 주문 기록은 그대로 남고, 삭제한 상품은 되돌릴 수 없습니다.`
            : ''
        }
        confirmLabel="삭제"
        variant="danger"
        isLoading={isDeleting}
        onConfirm={handle_delete_confirm}
        onCancel={() => setDeleteTarget(null)}
      />
    </section>
  )
}

export default AdminProductsPage
