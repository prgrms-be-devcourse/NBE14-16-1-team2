import { useState } from 'react'
import { Button, InputField } from '../common/index.js'

// 검증 규칙은 백엔드 OrderCreateRequest와 같게 맞춘다. (최종 검증은 서버가 한다)
const emailMaxLength = 255
const addressMaxLength = 255
const zipcodePattern = /^\d{5}$/ // 숫자 정확히 5자리 (백엔드 @Pattern("\\d{5}"))
// "@ 앞뒤에 글자가 있고 @ 뒤에 점이 있다" 정도만 확인. 자세한 형식 검사는 서버의 @Email이 맡는다.
const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

const initialFormValues = { email: '', address: '', zipcode: '' }

/**
 * 입력값 검증. 에러가 있는 칸만 { 칸이름: 메시지 }로 모아서 돌려준다.
 * 칸마다 "비었는지 → 형식 → 길이" 순서로 첫 번째 에러 하나만 넣는다.
 */
function validate_order_form(formValues) {
  const errors = {}

  const email = formValues.email.trim()
  if (!email) {
    errors.email = '이메일을 입력해주세요.'
  } else if (!emailPattern.test(email)) {
    errors.email = '이메일 형식이 올바르지 않습니다.'
  } else if (email.length > emailMaxLength) {
    errors.email = `이메일은 ${emailMaxLength}자 이하로 입력해 주세요.`
  }

  const address = formValues.address.trim()
  if (!address) {
    errors.address = '주소를 입력해주세요.'
  } else if (address.length > addressMaxLength) {
    errors.address = `주소는 ${addressMaxLength}자 이하로 입력해 주세요.`
  }

  const zipcode = formValues.zipcode.trim()
  if (!zipcode) {
    errors.zipcode = '우편번호를 입력해주세요.'
  } else if (!zipcodePattern.test(zipcode)) {
    errors.zipcode = '우편번호는 숫자 5자리로 입력해 주세요.'
  }

  return errors
}

/**
 * 고객 주문 폼 (Figma "Checkout - Address")
 * - 입력값과 입력 검증까지만 맡는다. 장바구니와 합쳐 주문 요청을 만드는 일은 부모(CustomerPage)가 한다.
 * - onSubmitOrder는 Promise를 돌려준다. 성공하면 입력칸을 비우고, 실패하면 오류 문구를 폼 안에 보여 준다.
 * props
 *  - isCartEmpty: 장바구니가 비었으면 true → 제출 막기
 *  - onSubmitOrder({ email, address, zipcode }): 검증을 통과한(앞뒤 공백 제거된) 값을 부모에게 전달
 */
function CustomerOrderForm({ isCartEmpty, onSubmitOrder }) {
  const [formValues, setFormValues] = useState(initialFormValues)
  const [fieldErrors, setFieldErrors] = useState({})
  const [submitError, setSubmitError] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)

  // 입력칸 공통 onChange: name으로 어떤 칸인지 구분해서 그 칸만 바꾼다
  function handle_change(event) {
    const { name, value } = event.target
    setFormValues((prevValues) => ({ ...prevValues, [name]: value }))
    // 고치기 시작한 칸은 에러를 지워 준다
    setFieldErrors((prevErrors) => ({ ...prevErrors, [name]: undefined }))
  }

  async function handle_submit(event) {
    event.preventDefault() // 빼면 페이지가 새로고침돼서 장바구니가 사라진다
    if (isSubmitting || isCartEmpty) {
      return
    }
    setSubmitError('')

    const errors = validate_order_form(formValues)
    setFieldErrors(errors)
    if (Object.keys(errors).length > 0) {
      return
    }

    setIsSubmitting(true)
    try {
      // 보낼 때도 앞뒤 공백을 제거한 값을 보낸다
      await onSubmitOrder({
        email: formValues.email.trim(),
        address: formValues.address.trim(),
        zipcode: formValues.zipcode.trim(),
      })
      setFormValues(initialFormValues)
      setFieldErrors({})
    } catch (error) {
      setSubmitError(error?.message ?? '주문하지 못했습니다. 잠시 후 다시 시도해 주세요.')
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <form className="checkout-form" noValidate onSubmit={handle_submit} aria-labelledby="checkout-title">
      <h2 id="checkout-title" className="checkout-form__title">
        주문 정보
      </h2>

      <InputField
        id="checkout-email"
        name="email"
        type="email"
        label="이메일"
        autoComplete="email"
        placeholder="customer@example.com"
        value={formValues.email}
        onChange={handle_change}
        error={fieldErrors.email}
        disabled={isSubmitting}
        isRequired
      />
      <InputField
        id="checkout-address"
        name="address"
        label="주소"
        description="같은 이메일·배송일·주소의 주문은 하나로 합쳐집니다."
        autoComplete="street-address"
        placeholder="서울시 강남구 테헤란로 1"
        value={formValues.address}
        onChange={handle_change}
        error={fieldErrors.address}
        disabled={isSubmitting}
        isRequired
      />
      <InputField
        id="checkout-zipcode"
        name="zipcode"
        label="우편번호"
        description="숫자 5자리"
        inputMode="numeric"
        autoComplete="postal-code"
        maxLength={5}
        placeholder="06234"
        value={formValues.zipcode}
        onChange={handle_change}
        error={fieldErrors.zipcode}
        disabled={isSubmitting}
        isRequired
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

      {isCartEmpty && <p className="form-notice">장바구니에 원두를 담은 뒤 주문할 수 있습니다.</p>}

      <Button type="submit" className="checkout-form__submit" isLoading={isSubmitting} disabled={isCartEmpty}>
        주문하기
      </Button>
    </form>
  )
}

export default CustomerOrderForm
