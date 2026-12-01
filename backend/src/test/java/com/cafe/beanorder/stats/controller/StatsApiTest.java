package com.cafe.beanorder.stats.controller;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.cafe.beanorder.order.entity.Order;
import com.cafe.beanorder.order.repository.OrderRepository;
import com.cafe.beanorder.order.entity.OrderStatus;
import com.cafe.beanorder.product.entity.Origin;
import com.cafe.beanorder.product.entity.Product;
import com.cafe.beanorder.product.repository.ProductRepository;

import tools.jackson.databind.json.JsonMapper;

/**
 * 관리자 통계 API 테스트.
 *
 * <p>오늘 날짜와 겹치지 않도록 2025년 날짜로 주문을 만든다.</p>
 * <pre>
 * 2025-02-28 23:59  A x10                 (50,000) → 3월 기간 밖
 * 2025-03-01 10:00  A x2 + B x1           (16,000)
 * 2025-03-01 15:00  C x1                  ( 7,000)
 * 2025-03-03 09:00  A x3                  (15,000)
 * 2025-03-03 11:00  B x5  취소            (30,000) → 매출 제외
 * 2025-04-10 12:00  D x1  (D는 이후 삭제) ( 8,000)
 * </pre>
 * 3월 1~3일 기준: 매출 38,000 / 주문 3건 / 판매 수량 7개.
 * 주문 후 A 가격을 9,000원으로 올려도 매출은 주문 당시 가격(5,000원)으로 계산돼야 한다.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class StatsApiTest {

	private static final String STATS_URL = "/api/admin/stats";
	private static final String LOGIN_URL = "/api/admin/login";
	/** application-test.properties 의 테스트 전용 관리자 비밀번호 */
	private static final String TEST_PASSWORD = "test-only-admin-password";
	private static final String MARCH_PERIOD = "from=2025-03-01&to=2025-03-03";

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private Clock clock;

	/** 토큰 없는 요청 (401 확인용) */
	private MockMvc mockMvc;

	/** 관리자 토큰이 붙은 요청 */
	private MockMvc adminMockMvc;

	private Product productA;
	private Product productB;
	private Product productC;
	private Product productD;

	@BeforeEach
	void set_up() throws Exception {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
		String adminToken = login_and_get_token();
		adminMockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity())
			.defaultRequest(get("/").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
			.build();

		productA = productRepository.save(Product.create("통계 콜롬비아", 5000, null, Origin.COLOMBIA, null));
		productB = productRepository.save(Product.create("통계 브라질", 6000, null, Origin.BRAZIL, null));
		productC = productRepository.save(Product.create("통계 에티오피아", 7000, null, Origin.ETHIOPIA, null));
		productD = productRepository.save(Product.create("통계 기타", 8000, null, Origin.OTHER, null));

		save_order(at(2025, 2, 28, 23, 59), productA, 10);

		Order march1Morning = order_at(at(2025, 3, 1, 10, 0));
		march1Morning.add_order_item(productA, 2);
		march1Morning.add_order_item(productB, 1);
		orderRepository.save(march1Morning);

		save_order(at(2025, 3, 1, 15, 0), productC, 1);
		save_order(at(2025, 3, 3, 9, 0), productA, 3);

		Order cancelled = order_at(at(2025, 3, 3, 11, 0));
		cancelled.add_order_item(productB, 5);
		cancelled.cancel();
		orderRepository.save(cancelled);

		save_order(at(2025, 4, 10, 12, 0), productD, 1);

		// 주문 이후 가격 변경·상품 삭제: 과거 매출에는 영향이 없어야 한다.
		productA.update_info("통계 콜롬비아", 9000, null, Origin.COLOMBIA, null);
		productD.mark_deleted();
		orderRepository.flush();
	}

	// ===== 요약 =====

	@Test
	void summary_excludes_cancelled_orders_and_uses_order_time_price() throws Exception {
		adminMockMvc.perform(get(STATS_URL + "/summary?" + MARCH_PERIOD))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.from").value("2025-03-01"))
			.andExpect(jsonPath("$.to").value("2025-03-03"))
			.andExpect(jsonPath("$.totalSales").value(38000))
			.andExpect(jsonPath("$.orderCount").value(3))
			.andExpect(jsonPath("$.averageOrderAmount").value(12666))
			.andExpect(jsonPath("$.itemQuantity").value(7))
			.andExpect(jsonPath("$.statusCounts.ordered").value(3))
			.andExpect(jsonPath("$.statusCounts.shipping").value(0))
			.andExpect(jsonPath("$.statusCounts.cancelled").value(1));
	}

	@Test
	void summary_counts_shipping_orders_as_sales() throws Exception {
		// 배송 예정일이 3월 1일 이하인 접수 주문을 배송 중으로 바꾼다 (스케줄러와 같은 쿼리).
		orderRepository.update_status_until(OrderStatus.ORDERED, OrderStatus.SHIPPING, LocalDate.of(2025, 3, 1));

		adminMockMvc.perform(get(STATS_URL + "/summary?" + MARCH_PERIOD))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalSales").value(38000))
			.andExpect(jsonPath("$.statusCounts.ordered").value(1))
			.andExpect(jsonPath("$.statusCounts.shipping").value(2))
			.andExpect(jsonPath("$.statusCounts.cancelled").value(1));
	}

	@Test
	void summary_today_delivery_counts_orders_delivered_today_except_cancelled() throws Exception {
		LocalDate today = LocalDate.now(clock);
		Order todayOrder = Order.create("today@example.com", "서울시 1", "06234", at(2024, 12, 31, 9, 0), today);
		todayOrder.add_order_item(productB, 2);
		orderRepository.save(todayOrder);

		Order cancelledToday = Order.create("today@example.com", "서울시 2", "06234", at(2024, 12, 31, 9, 0), today);
		cancelledToday.add_order_item(productC, 1);
		cancelledToday.cancel();
		orderRepository.saveAndFlush(cancelledToday);

		adminMockMvc.perform(get(STATS_URL + "/summary?" + MARCH_PERIOD))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.todayDelivery.date").value(today.toString()))
			.andExpect(jsonPath("$.todayDelivery.orderCount").value(1))
			.andExpect(jsonPath("$.todayDelivery.sales").value(12000));
	}

	@Test
	void summary_without_period_uses_last_30_days() throws Exception {
		LocalDate today = LocalDate.now(clock);
		adminMockMvc.perform(get(STATS_URL + "/summary"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.from").value(today.minusDays(29).toString()))
			.andExpect(jsonPath("$.to").value(today.toString()));
	}

	@Test
	void summary_of_period_without_orders_is_zero() throws Exception {
		adminMockMvc.perform(get(STATS_URL + "/summary?from=2025-06-01&to=2025-06-30"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totalSales").value(0))
			.andExpect(jsonPath("$.orderCount").value(0))
			.andExpect(jsonPath("$.averageOrderAmount").value(0));
	}

	// ===== 일별·월별 =====

	@Test
	void daily_sales_fills_days_without_orders_with_zero() throws Exception {
		adminMockMvc.perform(get(STATS_URL + "/daily-sales?" + MARCH_PERIOD))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(3))
			.andExpect(jsonPath("$[0].date").value("2025-03-01"))
			.andExpect(jsonPath("$[0].orderCount").value(2))
			.andExpect(jsonPath("$[0].sales").value(23000))
			.andExpect(jsonPath("$[1].date").value("2025-03-02"))
			.andExpect(jsonPath("$[1].orderCount").value(0))
			.andExpect(jsonPath("$[1].sales").value(0))
			.andExpect(jsonPath("$[2].date").value("2025-03-03"))
			.andExpect(jsonPath("$[2].orderCount").value(1))
			.andExpect(jsonPath("$[2].sales").value(15000));
	}

	@Test
	void monthly_sales_returns_all_12_months() throws Exception {
		adminMockMvc.perform(get(STATS_URL + "/monthly-sales?year=2025"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(12))
			.andExpect(jsonPath("$[0].month").value(1))
			.andExpect(jsonPath("$[0].sales").value(0))
			.andExpect(jsonPath("$[1].month").value(2))
			.andExpect(jsonPath("$[1].orderCount").value(1))
			.andExpect(jsonPath("$[1].sales").value(50000))
			.andExpect(jsonPath("$[2].month").value(3))
			.andExpect(jsonPath("$[2].orderCount").value(3))
			.andExpect(jsonPath("$[2].sales").value(38000))
			.andExpect(jsonPath("$[3].month").value(4))
			.andExpect(jsonPath("$[3].sales").value(8000))
			.andExpect(jsonPath("$[11].month").value(12))
			.andExpect(jsonPath("$[11].sales").value(0));
	}

	// ===== 많이 팔린 상품 =====

	@Test
	void top_products_orders_by_quantity_then_sales() throws Exception {
		// A 5개(25,000) > C 1개(7,000) = B 1개(6,000) → 수량이 같으면 매출이 큰 C가 먼저. 취소된 B 5개는 제외.
		adminMockMvc.perform(get(STATS_URL + "/top-products?" + MARCH_PERIOD))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(3))
			.andExpect(jsonPath("$[0].rank").value(1))
			.andExpect(jsonPath("$[0].productId").value(productA.getId()))
			.andExpect(jsonPath("$[0].quantity").value(5))
			.andExpect(jsonPath("$[0].sales").value(25000))
			.andExpect(jsonPath("$[0].origin").value("COLOMBIA"))
			.andExpect(jsonPath("$[1].productId").value(productC.getId()))
			.andExpect(jsonPath("$[2].productId").value(productB.getId()))
			.andExpect(jsonPath("$[2].quantity").value(1));
	}

	@Test
	void top_products_respects_limit() throws Exception {
		adminMockMvc.perform(get(STATS_URL + "/top-products?" + MARCH_PERIOD + "&limit=1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].productId").value(productA.getId()));
	}

	@Test
	void top_products_includes_deleted_product_with_flag() throws Exception {
		adminMockMvc.perform(get(STATS_URL + "/top-products?from=2025-04-01&to=2025-04-30"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].productId").value(productD.getId()))
			.andExpect(jsonPath("$[0].isDeleted").value(true));
	}

	@Test
	void top_products_of_period_without_orders_is_empty() throws Exception {
		adminMockMvc.perform(get(STATS_URL + "/top-products?from=2025-06-01&to=2025-06-30"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(0));
	}

	// ===== 입력 검사 =====

	@Test
	void from_after_to_returns_400() throws Exception {
		expect_invalid_input(adminMockMvc.perform(get(STATS_URL + "/summary?from=2025-03-03&to=2025-03-01")));
	}

	@Test
	void period_longer_than_366_days_returns_400() throws Exception {
		expect_invalid_input(adminMockMvc.perform(get(STATS_URL + "/daily-sales?from=2024-01-01&to=2025-03-01")));
	}

	@Test
	void invalid_date_format_returns_400() throws Exception {
		expect_invalid_input(adminMockMvc.perform(get(STATS_URL + "/daily-sales?from=2025-13-01")));
	}

	@Test
	void invalid_limit_returns_400() throws Exception {
		expect_invalid_input(adminMockMvc.perform(get(STATS_URL + "/top-products?limit=0")));
		expect_invalid_input(adminMockMvc.perform(get(STATS_URL + "/top-products?limit=11")));
	}

	@Test
	void invalid_year_returns_400() throws Exception {
		expect_invalid_input(adminMockMvc.perform(get(STATS_URL + "/monthly-sales?year=1999")));
	}

	// ===== 관리자 인증 =====

	@Test
	void stats_apis_require_admin_token() throws Exception {
		expect_unauthorized(mockMvc.perform(get(STATS_URL + "/summary")));
		expect_unauthorized(mockMvc.perform(get(STATS_URL + "/daily-sales")));
		expect_unauthorized(mockMvc.perform(get(STATS_URL + "/monthly-sales")));
		expect_unauthorized(mockMvc.perform(get(STATS_URL + "/top-products")));
	}

	// ===== 도우미 =====

	private static LocalDateTime at(int year, int month, int day, int hour, int minute) {
		return LocalDateTime.of(year, month, day, hour, minute);
	}

	/** 주문 시각과 같은 날을 배송 예정일로 둔 주문 (통계는 주문 시각 기준이라 배송일은 결과에 영향이 없다) */
	private static Order order_at(LocalDateTime orderedAt) {
		return Order.create("stats@example.com", "서울시 강남구 " + orderedAt, "06234", orderedAt,
			orderedAt.toLocalDate());
	}

	private void save_order(LocalDateTime orderedAt, Product product, int quantity) {
		Order order = order_at(orderedAt);
		order.add_order_item(product, quantity);
		orderRepository.save(order);
	}

	private String login_and_get_token() throws Exception {
		String body = mockMvc.perform(post(LOGIN_URL).contentType(MediaType.APPLICATION_JSON)
				.content("{\"password\":\"" + TEST_PASSWORD + "\"}"))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return jsonMapper.readTree(body).get("token").asString();
	}

	private static void expect_invalid_input(ResultActions resultActions) throws Exception {
		resultActions
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	private static void expect_unauthorized(ResultActions resultActions) throws Exception {
		resultActions
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
	}
}
