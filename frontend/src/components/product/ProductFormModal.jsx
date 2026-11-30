import { useState } from 'react'
import { Button, InputField, Modal, SelectField, TextareaField } from '../common/index.js'
import { originOptions } from '../../api/productApi.js'

const productFormId = 'product-form'
const productNameMaxLength = 100
const imagePathMaxLength = 255
const priceMaxValue = 2147483647 // 서버 Integer 최댓값

const emptyForm = { productName: '', price: '', description: '', origin: '', imagePath: '' }

// 수정할 상품(product)이 있으면 그 값으로, 없으면 빈 값으로 입력창을 채운다.
function to_form_values(product) {
  if (!product) {
    return emptyForm
  }
  return {
    productName: product.productName ?? '',
    price: String(product.price ?? ''),
    description: product.description ?? '',
    origin: product.origin ?? '',
    imagePath: product.imagePath ?? '',
  }
}

// 서버 규칙(ProductRequest)과 같은 기준으로 먼저 검사한다. 오류가 없으면 빈 객체.
function validate_form(formValues) {
  const errors = {}
  const productName = formValues.productName.trim()
  if (!productName) {
    errors.productName = '상품명을 입력해 주세요.'
  } else if (productName.length > productNameMaxLength) {
    errors.productName = `상품명은 ${productNameMaxLength}자 이하로 입력해 주세요.`
  }

  const priceText = formValues.price.trim()
  if (!priceText) {
    errors.price = '가격을 입력해 주세요.'
  } else if (!/^\d+$/.test(priceText) || Number(priceText) < 1) {
    errors.price = '가격은 1원 이상의 정수로 입력해 주세요.'
  } else if (Number(priceText) > priceMaxValue) {
    errors.price = '가격이 너무 큽니다.'
  }

  if (!formValues.origin) {
    errors.origin = '원산지를 선택해 주세요.'
  }

  if (formValues.imagePath.trim().length > imagePathMaxLength) {
    errors.imagePath = `이미지 경로는 ${imagePathMaxLength}자 이하로 입력해 주세요.`
  }
  return errors
}

// 서버로 보낼 요청 본문. 비어 있는 설명·이미지 경로는 null로 보낸다.
function to_request_body(formValues) {
  const description = formValues.description.trim()
  const imagePath = formValues.imagePath.trim()
  return {
    productName: formValues.productName.trim(),
    price: Number(formValues.price.trim()),
    description: description || null,
    origin: formValues.origin,
    imagePath: imagePath || null,
  }
}

/**
 * 관리자 상품 등록·수정 모달.
 * - product가 있으면 수정, 없으면 등록 모드.
 * - onSubmit(requestBody)는 Promise를 돌려준다. 실패하면 오류 문구를 모달 안에 보여 주고 닫지 않는다.
 * - 열 때마다 새로 그려지도록 부모에서 key를 바꿔 준다. (이전 입력값이 남지 않게)
 */
function ProductFormModal({ isOpen, product, onSubmit, onClose }) {
  const [formValues, setFormValues] = useState(() => to_form_values(product))
  const [fieldErrors, setFieldErrors] = useState({})
  const [submitError, setSubmitError] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)
  const isEditMode = Boolean(product)

  function handle_change(event) {
    const { name, value } = event.target
    setFormValues((previousValues) => ({ ...previousValues, [name]: value }))
    setFieldErrors((previousErrors) => ({ ...previousErrors, [name]: '' }))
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
      isOpen={isOpen}
      title={isEditMode ? '상품 수정' : '상품 등록'}
      onClose={handle_close}
      footer={
        <>
          <Button variant="secondary" onClick={handle_close} disabled={isSubmitting}>
            취소
          </Button>
          <Button type="submit" form={productFormId} isLoading={isSubmitting}>
            {isEditMode ? '수정 저장' : '등록'}
          </Button>
        </>
      }
    >
      <form id={productFormId} className="product-form" noValidate onSubmit={handle_submit}>
        <InputField
          id="product-name"
          label="상품명"
          name="productName"
          required
          maxLength={productNameMaxLength}
          value={formValues.productName}
          onChange={handle_change}
          error={fieldErrors.productName}
          readOnly={isSubmitting}
          data-autofocus
        />
        <InputField
          id="product-price"
          label="가격(원)"
          name="price"
          type="text"
          inputMode="numeric"
          required
          value={formValues.price}
          onChange={handle_change}
          error={fieldErrors.price}
          readOnly={isSubmitting}
        />
        <SelectField
          id="product-origin"
          label="원산지"
          name="origin"
          required
          placeholder="원산지를 선택하세요"
          options={originOptions}
          value={formValues.origin}
          onChange={handle_change}
          error={fieldErrors.origin}
          disabled={isSubmitting}
        />
        <TextareaField
          id="product-description"
          label="설명"
          name="description"
          value={formValues.description}
          onChange={handle_change}
          readOnly={isSubmitting}
        />
        <InputField
          id="product-image-path"
          label="이미지 경로"
          name="imagePath"
          description="비워 두면 기본 이미지로 표시됩니다."
          maxLength={imagePathMaxLength}
          value={formValues.imagePath}
          onChange={handle_change}
          error={fieldErrors.imagePath}
          readOnly={isSubmitting}
        />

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

export default ProductFormModal
