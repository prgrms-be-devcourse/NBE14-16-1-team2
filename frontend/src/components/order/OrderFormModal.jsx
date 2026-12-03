import { useEffect, useState } from 'react'
import { Button, InputField, Modal, SelectField } from '../common/index.js'
import { format_price, get_products } from '../../api/productApi.js'
import { maxOrderQuantity } from './orderQuantity.js'

const orderFormId = 'order-form'
const addressMaxLength = 255
const zipcodeMaxLength = 10

let nextRowKey = 0
function new_row(productId = '', quantity = '1') {
  nextRowKey += 1
  return { rowKey: nextRowKey, productId: String(productId), quantity: String(quantity) }
}

// 수정할 주문의 현재 값으로 입력창을 채운다.
function to_form_values(order) {
  return {
    address: order.address ?? '',
    zipcode: order.zipcode ?? '',
    items: order.items.map((item) => new_row(item.productId, item.quantity)),
  }
}

// 서버 규칙(OrderUpdateRequest)과 같은 기준으로 먼저 검사한다. 오류가 없으면 빈 객체.
function validate_form(formValues) {
  const errors = {}
  const address = formValues.address.trim()
  if (!address) {
    errors.address = '주소를 입력해 주세요.'
  } else if (address.length > addressMaxLength) {
    errors.address = `주소는 ${addressMaxLength}자 이하로 입력해 주세요.`
  }

  const zipcode = formValues.zipcode.trim()
  if (!zipcode) {
    errors.zipcode = '우편번호를 입력해 주세요.'
  } else if (zipcode.length > zipcodeMaxLength) {
    errors.zipcode = `우편번호는 ${zipcodeMaxLength}자 이하로 입력해 주세요.`
  }

  if (formValues.items.length === 0) {
    errors.items = '주문 상품을 하나 이상 넣어 주세요.'
  }
  formValues.items.forEach((row) => {
    if (!row.productId) {
      errors[`product-${row.rowKey}`] = '상품을 선택해 주세요.'
    }
    const quantityText = row.quantity.trim()
    if (!/^\d+$/.test(quantityText) || Number(quantityText) < 1) {
      errors[`quantity-${row.rowKey}`] = '수량은 1 이상의 정수로 입력해 주세요.'
    } else if (Number(quantityText) > maxOrderQuantity) {
      errors[`quantity-${row.rowKey}`] = `상품별 수량은 ${maxOrderQuantity}개 이하여야 합니다.`
    }
  })
  return errors
}

// 서버로 보낼 요청 본문. 같은 상품이 여러 줄이면 서버가 수량을 합친다.
function to_request_body(formValues) {
  return {
    address: formValues.address.trim(),
    zipcode: formValues.zipcode.trim(),
    items: formValues.items.map((row) => ({ productId: Number(row.productId), quantity: Number(row.quantity.trim()) })),
  }
}

/**
 * 관리자 주문 수정 모달 (주문 완료 상태에서만 연다)
 * - 주소·우편번호와 주문 상품 목록(상품·수량)을 고친다. PUT이므로 바꾸지 않은 값도 함께 보낸다.
 * - 이미 있던 상품은 주문 당시 단가가 유지되고, 새로 넣은 상품만 현재 가격이 된다. (서버 규칙)
 * - 상품 선택지는 고객 상품 목록(삭제 상품 제외)이다. 주문에 있던 상품이 삭제됐다면 빼야 저장된다.
 * - onSubmit(requestBody)는 Promise를 돌려준다. 실패하면 오류 문구를 모달 안에 보여 주고 닫지 않는다.
 * - 열 때마다 새로 그려지도록 부모에서 key를 바꿔 준다. (이전 입력값이 남지 않게)
 */
function OrderFormModal({ order, onSubmit, onClose }) {
  const [formValues, setFormValues] = useState(() => to_form_values(order))
  const [fieldErrors, setFieldErrors] = useState({})
  const [submitError, setSubmitError] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)

  const [products, setProducts] = useState([])
  const [isProductsLoading, setIsProductsLoading] = useState(true)
  const [productsError, setProductsError] = useState('')

  // 상품 선택지를 불러온다. (삭제되지 않은 상품만)
  useEffect(() => {
    let isIgnored = false
    get_products()
      .then((loadedProducts) => {
        if (!isIgnored) {
          setProducts(loadedProducts ?? [])
        }
      })
      .catch((error) => {
        if (!isIgnored) {
          setProductsError(error?.message ?? '상품 목록을 불러오지 못했습니다.')
        }
      })
      .finally(() => {
        if (!isIgnored) {
          setIsProductsLoading(false)
        }
      })
    return () => {
      isIgnored = true
    }
  }, [])

  // 선택지: 판매 중인 상품 + 이 주문에 있던 상품 중 지금은 삭제된 상품(표시용)
  const productOptions = products.map((product) => ({
    value: String(product.productId),
    label: `${product.productName} (${format_price(product.price)})`,
  }))
  order.items.forEach((item) => {
    const isOnSale = products.some((product) => product.productId === item.productId)
    if (!isOnSale && !productOptions.some((option) => option.value === String(item.productId))) {
      productOptions.push({ value: String(item.productId), label: `${item.productName} (판매 중지 - 빼야 저장됩니다)` })
    }
  })

  function handle_change(event) {
    const { name, value } = event.target
    setFormValues((previousValues) => ({ ...previousValues, [name]: value }))
    setFieldErrors((previousErrors) => ({ ...previousErrors, [name]: '' }))
  }

  function handle_item_change(rowKey, fieldName, value) {
    setFormValues((previousValues) => ({
      ...previousValues,
      items: previousValues.items.map((row) => (row.rowKey === rowKey ? { ...row, [fieldName]: value } : row)),
    }))
    const errorKey = fieldName === 'productId' ? `product-${rowKey}` : `quantity-${rowKey}`
    setFieldErrors((previousErrors) => ({ ...previousErrors, [errorKey]: '', items: '' }))
  }

  function add_item_row() {
    setFormValues((previousValues) => ({ ...previousValues, items: [...previousValues.items, new_row()] }))
    setFieldErrors((previousErrors) => ({ ...previousErrors, items: '' }))
  }

  function remove_item_row(rowKey) {
    setFormValues((previousValues) => ({
      ...previousValues,
      items: previousValues.items.filter((row) => row.rowKey !== rowKey),
    }))
  }

  function handle_close() {
    if (!isSubmitting) {
      onClose()
    }
  }

  async function handle_submit(event) {
    event.preventDefault()
    if (isSubmitting) {
      return
    }
    setSubmitError('')

    const errors = validate_form(formValues)
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) {
      return
    }

    setIsSubmitting(true)
    try {
      await onSubmit(to_request_body(formValues))
    } catch (error) {
      // 401은 로그인 화면으로 이동 중이므로 따로 표시하지 않는다.
      if (error?.kind !== 'unauthorized') {
        setSubmitError(error?.message ?? '저장하지 못했습니다. 다시 시도해 주세요.')
      }
      setIsSubmitting(false)
    }
  }

  return (
    <Modal
      isOpen
      title={`주문 #${order.orderId} 수정`}
      onClose={handle_close}
      footer={
        <>
          <Button variant="secondary" onClick={handle_close} disabled={isSubmitting}>
            닫기
          </Button>
          <Button type="submit" form={orderFormId} isLoading={isSubmitting} disabled={isProductsLoading}>
            수정 저장
          </Button>
        </>
      }
    >
      <form id={orderFormId} className="order-form" noValidate onSubmit={handle_submit}>
        <InputField
          id="order-address"
          label="주소"
          name="address"
          required
          maxLength={addressMaxLength}
          value={formValues.address}
          onChange={handle_change}
          error={fieldErrors.address}
          readOnly={isSubmitting}
          data-autofocus
        />
        <InputField
          id="order-zipcode"
          label="우편번호"
          name="zipcode"
          required
          maxLength={zipcodeMaxLength}
          value={formValues.zipcode}
          onChange={handle_change}
          error={fieldErrors.zipcode}
          readOnly={isSubmitting}
        />

        <fieldset className="order-form__items">
          <legend className="field__label">주문 상품 (필수)</legend>
          <p className="field__description">
            이미 있던 상품은 주문 당시 가격이 유지되고, 새로 넣은 상품만 현재 가격이 적용됩니다.
          </p>

          {productsError && (
            <p className="form-alert" role="alert">
              <span className="form-alert__icon" aria-hidden="true">
                !
              </span>
              <span>{productsError}</span>
            </p>
          )}

          {formValues.items.map((row, index) => (
            <div key={row.rowKey} className="order-form__item-row">
              <SelectField
                id={`order-item-product-${row.rowKey}`}
                label={`상품 ${index + 1}`}
                placeholder={isProductsLoading ? '상품 목록을 불러오는 중…' : '상품을 선택하세요'}
                options={productOptions}
                value={row.productId}
                onChange={(event) => handle_item_change(row.rowKey, 'productId', event.target.value)}
                error={fieldErrors[`product-${row.rowKey}`]}
                disabled={isSubmitting || isProductsLoading}
              />
              <InputField
                id={`order-item-quantity-${row.rowKey}`}
                label="수량"
                type="text"
                inputMode="numeric"
                value={row.quantity}
                onChange={(event) => handle_item_change(row.rowKey, 'quantity', event.target.value)}
                error={fieldErrors[`quantity-${row.rowKey}`]}
                readOnly={isSubmitting}
              />
              <Button
                variant="secondary"
                onClick={() => remove_item_row(row.rowKey)}
                disabled={isSubmitting}
                aria-label={`상품 ${index + 1} 빼기`}
              >
                빼기
              </Button>
            </div>
          ))}

          {fieldErrors.items && (
            <p className="field__error" role="alert">
              {fieldErrors.items}
            </p>
          )}

          <div>
            <Button variant="secondary" onClick={add_item_row} disabled={isSubmitting}>
              + 상품 추가
            </Button>
          </div>
        </fieldset>

        {submitError && (
          <p className="form-alert" role="alert">
            <span className="form-alert__icon" aria-hidden="true">
              !
            </span>
            <span>
              <span className="visually-hidden">오류: </span>
              {submitError}
            </span>
          </p>
        )}
      </form>
    </Modal>
  )
}

export default OrderFormModal
