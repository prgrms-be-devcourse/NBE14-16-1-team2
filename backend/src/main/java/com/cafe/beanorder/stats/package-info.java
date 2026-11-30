/**
 * 관리자 통계 (심화 과제). 주문 데이터를 읽어 집계만 하고, 주문·상품 데이터는 바꾸지 않는다.
 *
 * <ul>
 *   <li>AdminStatsController(/api/admin/stats): 기간 요약, 일별·월별 매출, 많이 팔린 상품 순위.
 *       관리자 토큰 검사는 global.security 가 담당한다.</li>
 *   <li>StatsRepository: 집계 쿼리(group by, sum, count). 매출은 주문 당시 단가 × 수량이다.</li>
 *   <li>StatsService: 기간 기본값·검사, 빈 날짜·빈 달을 0으로 채우기, 순위 붙이기.</li>
 * </ul>
 */
package com.cafe.beanorder.stats;
