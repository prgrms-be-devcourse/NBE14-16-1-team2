package com.cafe.beanorder.order.controller;

import com.cafe.beanorder.order.entity.Order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.cafe.beanorder.product.entity.Origin;
import com.cafe.beanorder.product.entity.Product;
import com.cafe.beanorder.support.MutableTestClock;

/**
 * POST /api/orders 통합 테스트. 실제 DB(H2)까지 거쳐 병합 결과가 저장되는지 확인한다.
 * 시각은 MutableTestClock 으로 고정한다.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class OrderApiTest {

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
	private static final String URL = "/api/orders";

	@TestConfiguration
	static class FixedClockConfig {

		@Bean
		@Primary
		MutableTestClock mutableTestClock() {
			return new MutableTestClock(TODAY.atTime(10, 0).atZone(SEOUL).toInstant(), SEOUL);
		}

	}

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private EntityManager entityManager;

	@Autowired
	private MutableTestClock clock;

	private MockMvc mockMvc;

	private Long colombiaId;
	private Long brazilId;

	@BeforeEach
	void set_up() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
		set_now(TODAY.atTime(10, 0));
		colombiaId = save_product("Colombia Narino", 5000, false);
		brazilId = save_product("Brazil Serra Do Caparao", 6000, false);
	}

	// ===== 생성과 병합 =====

	@Test
	void first_order_returns_201_with_merged_false() throws Exception {
		post_order("a@test.com", "서울시 강남구 테헤란로 1", items(colombiaId, 2))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.orderId").isNumber())
			.andExpect(jsonPath("$.merged").value(false))
			.andExpect(jsonPath("$.status").value("ORDERED"))
			.andExpect(jsonPath("$.deliveryDate").value("2026-11-30"))
			.andExpect(jsonPath("$.totalPrice").value(10000))
			.andExpect(jsonPath("$.items[0].orderItemId").isNumber())
			.andExpect(jsonPath("$.items[0].productName").value("Colombia Narino"))
			.andExpect(jsonPath("$.items[0].orderPrice").value(5000));
	}

	@Test
	void second_order_with_same_email_date_address_is_merged_and_saved() throws Exception {
		Long orderId = order_id_of(post_order("a@test.com", "서울시 강남구 테헤란로 1", items(colombiaId, 2)));

		set_now(TODAY.atTime(13, 0));
		post_order("a@test.com", "  서울시 강남구 테헤란로 1 ", items(colombiaId, 1) + "," + items(brazilId, 1))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.merged").value(true))
			.andExpect(jsonPath("$.orderId").value(orderId))
			.andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.items[0].quantity").value(3))
			.andExpect(jsonPath("$.items[1].orderItemId").isNumber())
			.andExpect(jsonPath("$.totalPrice").value(5000 * 3 + 6000));

		// 💡 응답만 맞는 게 아니라 DB에도 반영됐는지 다시 읽어서 확인
		entityManager.flush();
		entityManager.clear();
		assertThat(order_count()).isEqualTo(1L);
		Order saved = entityManager.find(Order.class, orderId);
		assertThat(saved.getOrderItems()).hasSize(2);
	}

	@Test
	void different_address_creates_separate_order() throws Exception {
		post_order("a@test.com", "서울시 강남구 테헤란로 1", items(colombiaId, 1));

		post_order("a@test.com", "부산시 해운대구 1", items(colombiaId, 1))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.merged").value(false));

		assertThat(order_count()).isEqualTo(2L);
	}

	@Test
	void order_after_14_goes_to_next_delivery_group_and_is_not_merged() throws Exception {
		set_now(TODAY.atTime(13, 59, 59));
		post_order("a@test.com", "서울", items(colombiaId, 1))
			.andExpect(jsonPath("$.deliveryDate").value("2026-11-30"));

		set_now(TODAY.atTime(14, 0, 0));
		post_order("a@test.com", "서울", items(colombiaId, 1))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.deliveryDate").value("2026-12-01"))
			.andExpect(jsonPath("$.merged").value(false));
	}

	@Test
	void cancelled_order_is_not_merge_target() throws Exception {
		Long orderId = order_id_of(post_order("a@test.com", "서울", items(colombiaId, 1)));
		entityManager.find(Order.class, orderId).cancel();

		post_order("a@test.com", "서울", items(colombiaId, 1))
			.andExpect(jsonPath("$.merged").value(false));
	}

	// ===== 실패 =====

	@Test
	void deleted_product_returns_404() throws Exception {
		Long deletedId = save_product("Ethiopia Sidamo", 7000, true);

		post_order("a@test.com", "서울", items(deletedId, 1))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));

		assertThat(order_count()).isZero();
	}

	@Test
	void unknown_product_returns_404() throws Exception {
		post_order("a@test.com", "서울", items(999999L, 1))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
	}

	@Test
	void invalid_request_returns_400() throws Exception {
		post_order("not-an-email", "서울", items(colombiaId, 1))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		post_order("a@test.com", "서울", items(colombiaId, 0))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		post_order("a@test.com", "서울", "")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void accepts_999_but_rejects_1000_and_max_integer_quantity() throws Exception {
		post_order("limit@test.com", "서울", items(colombiaId, 999))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.items[0].quantity").value(999));
		for (int quantity : new int[] {1000, Integer.MAX_VALUE}) {
			post_order("invalid@test.com", "서울", items(colombiaId, quantity))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
		assertThat(order_count()).isEqualTo(1);
	}

	@Test
	void duplicate_product_rows_cannot_bypass_quantity_limit() throws Exception {
		post_order("duplicate@test.com", "서울", items(colombiaId, 999) + "," + items(colombiaId, 1))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("999")));
		assertThat(order_count()).isZero();
	}

	@Test
	void existing_order_cannot_exceed_999_after_merge() throws Exception {
		Long orderId = order_id_of(post_order("merge-limit@test.com", "서울", items(colombiaId, 999))
			.andExpect(status().isCreated()));
		post_order("merge-limit@test.com", "서울", items(colombiaId, 1))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		assertThat(entityManager.find(Order.class, orderId).getOrderItems().getFirst().getQuantity())
			.isEqualTo(999);
	}

	// ===== 도우미 =====

	private ResultActions post_order(String email, String address, String itemsJson) throws Exception {
		String body = """
			{"email":"%s","address":"%s","zipcode":"06234","items":[%s]}
			""".formatted(email, address, itemsJson);
		return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String items(Long productId, int quantity) {
		return "{\"productId\":%d,\"quantity\":%d}".formatted(productId, quantity);
	}

	private Long order_id_of(ResultActions result) throws Exception {
		String json = result.andReturn().getResponse().getContentAsString();
		return Long.valueOf(json.replaceAll(".*\"orderId\":(\\d+).*", "$1"));
	}

	private Long save_product(String name, int price, boolean deleted) {
		Product product = Product.create(name, price, null, Origin.COLOMBIA, null);
		if (deleted) {
			product.mark_deleted();
		}
		entityManager.persist(product);
		entityManager.flush();
		return product.getId();
	}

	private long order_count() {
		return entityManager.createQuery("select count(o) from Order o", Long.class).getSingleResult();
	}

	private void set_now(LocalDateTime now) {
		clock.set_instant(now.atZone(SEOUL).toInstant());
	}

}
