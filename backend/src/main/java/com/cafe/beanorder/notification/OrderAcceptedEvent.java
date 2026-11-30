package com.cafe.beanorder.notification;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 고객 주문 접수 이벤트. 주문 생성 요청 하나가 성공할 때마다 1개 발행한다. (새 주문·기존 주문 병합 모두)
 *
 * <ul>
 *   <li>엔티티·지연 로딩 컬렉션 대신 값만 담은 불변 객체다. 트랜잭션이 끝난 뒤 다른 스레드에서 읽어도 안전하다.</li>
 *   <li>고객 이메일·주소·우편번호는 담지 않는다. (관리자 팝업·Discord 로 나가는 정보)</li>
 *   <li>added* 는 이번 요청으로 늘어난 값, orderTotal* 는 병합 후(또는 새 주문의) 주문 전체 누적 값이다.</li>
 * </ul>
 *
 * @param eventId          이벤트 식별자 (UUID). 프론트 중복 표시 방지·로그 추적용
 * @param orderId          알림 대상 주문 번호 (병합이면 기존 주문 번호)
 * @param acceptedAt       이번 요청의 접수 시각 (병합돼도 기존 주문 시각이 아니라 이번 시각)
 * @param merged           기존 주문에 병합됐는지
 * @param deliveryDate     배송 예정일
 * @param addedQuantity    이번 요청으로 늘어난 총 수량
 * @param addedAmount      이번 요청으로 늘어난 주문 금액 (병합 시 기존 상품은 기존 주문 당시 단가 기준)
 * @param orderTotalQuantity 주문 전체 누적 수량
 * @param orderTotalAmount 주문 전체 누적 금액
 */
public record OrderAcceptedEvent(
		String eventId,
		Long orderId,
		LocalDateTime acceptedAt,
		boolean merged,
		LocalDate deliveryDate,
		int addedQuantity,
		long addedAmount,
		int orderTotalQuantity,
		long orderTotalAmount) {
}
