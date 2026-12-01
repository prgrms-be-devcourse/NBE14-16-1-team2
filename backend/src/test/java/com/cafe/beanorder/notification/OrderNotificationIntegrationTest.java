package com.cafe.beanorder.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import com.cafe.beanorder.global.error.BusinessException;
import com.cafe.beanorder.notification.discord.DiscordWebhookClient;
import com.cafe.beanorder.notification.sse.AdminNotificationSseService;
import com.cafe.beanorder.order.dto.request.OrderCreateRequest;
import com.cafe.beanorder.order.dto.request.OrderItemRequest;
import com.cafe.beanorder.order.repository.OrderRepository;
import com.cafe.beanorder.order.service.OrderService;
import com.cafe.beanorder.product.entity.Origin;
import com.cafe.beanorder.product.entity.Product;
import com.cafe.beanorder.product.repository.ProductRepository;

import tools.jackson.databind.json.JsonMapper;

/**
 * 주문 접수 → 커밋 후 알림 연결 통합 테스트.
 * 실제 트랜잭션을 커밋해야 하므로 @Transactional 을 쓰지 않고, 다른 테스트와 데이터가 섞이지 않도록 별도 인메모리 DB 를 쓴다.
 * SSE 전송·Discord 전송은 Mock 으로 바꿔 호출 여부·시점만 본다. (실제 전송은 각 단위·서버 테스트에서 확인)
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:order-notification-test;DB_CLOSE_DELAY=-1")
class OrderNotificationIntegrationTest {

	private static final String EMAIL = "notify@example.com";
	private static final String ADDRESS = "서울시 중구 세종대로 110";

	@MockitoBean
	private AdminNotificationSseService adminNotificationSseService;

	@MockitoBean
	private DiscordWebhookClient discordWebhookClient;

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private OrderService orderService;

	@Autowired
	private OrderRepository orderRepository;

	@Autowired
	private ProductRepository productRepository;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private JsonMapper jsonMapper;

	private MockMvc mockMvc;
	private Long productId;

	@BeforeEach
	void set_up() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
		orderRepository.deleteAll();
		productId = productRepository.save(Product.create("Colombia Narino", 5000, null, Origin.COLOMBIA, null)).getId();
		reset(adminNotificationSseService, discordWebhookClient);
		when(discordWebhookClient.is_enabled()).thenReturn(true);
	}

	@Test
	void new_and_merged_orders_each_notify_once_after_commit() throws Exception {
		post_order(2).andExpect(status().isCreated()).andExpect(jsonPath("$.merged").value(false));
		ArgumentCaptor<OrderAcceptedEvent> first = ArgumentCaptor.forClass(OrderAcceptedEvent.class);
		verify(adminNotificationSseService, timeout(2000).times(1)).broadcast_order_accepted(first.capture());
		verify(discordWebhookClient, timeout(2000).times(1)).send_order_accepted(any());

		post_order(1).andExpect(status().isCreated()).andExpect(jsonPath("$.merged").value(true));
		ArgumentCaptor<OrderAcceptedEvent> events = ArgumentCaptor.forClass(OrderAcceptedEvent.class);
		verify(adminNotificationSseService, timeout(2000).times(2)).broadcast_order_accepted(events.capture());
		verify(discordWebhookClient, timeout(2000).times(2)).send_order_accepted(any());

		List<OrderAcceptedEvent> all = events.getAllValues();
		assertThat(all.get(0).merged()).isFalse();
		assertThat(all.get(1).merged()).isTrue();
		assertThat(all.get(1).orderId()).isEqualTo(all.get(0).orderId());
		assertThat(all.get(1).addedQuantity()).isEqualTo(1);
		assertThat(all.get(1).orderTotalQuantity()).isEqualTo(3);
		assertThat(all.get(0).eventId()).isNotEqualTo(all.get(1).eventId());
	}

	@Test
	void no_notification_until_commit_and_none_after_rollback() {
		// 같은 트랜잭션 안에서는 주문이 만들어져도 알림이 가지 않고, 롤백되면 끝까지 가지 않는다.
		transactionTemplate.executeWithoutResult(status -> {
			orderService.create_order(request(1));
			verify(adminNotificationSseService, never()).broadcast_order_accepted(any());
			status.setRollbackOnly();
		});
		verify(adminNotificationSseService, after(500).never()).broadcast_order_accepted(any());
		verify(discordWebhookClient, never()).send_order_accepted(any());
		assertThat(orderRepository.count()).isZero();

		// 커밋되면 그때 알림
		transactionTemplate.executeWithoutResult(status -> {
			orderService.create_order(request(1));
			verify(adminNotificationSseService, never()).broadcast_order_accepted(any());
		});
		verify(adminNotificationSseService, timeout(2000).times(1)).broadcast_order_accepted(any());
	}

	@Test
	void failed_order_sends_no_notification() throws Exception {
		mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
				.content(jsonMapper.writeValueAsString(new OrderCreateRequest(EMAIL, ADDRESS, "04524",
						List.of(new OrderItemRequest(999_999L, 1)))))) // 없는 상품
			.andExpect(status().isNotFound());
		verify(adminNotificationSseService, after(500).never()).broadcast_order_accepted(any());
		verify(discordWebhookClient, never()).send_order_accepted(any());
	}

	@Test
	void notification_failures_do_not_affect_order_response_or_data() throws Exception {
		doThrow(new IllegalStateException("SSE 실패")).when(adminNotificationSseService).broadcast_order_accepted(any());
		doThrow(new IllegalStateException("Discord 실패")).when(discordWebhookClient).send_order_accepted(any());

		post_order(2).andExpect(status().isCreated()).andExpect(jsonPath("$.orderId").isNumber());

		verify(discordWebhookClient, timeout(2000)).send_order_accepted(any());
		assertThat(orderRepository.count()).isEqualTo(1);
	}

	@Test
	void discord_disabled_still_sends_admin_sse() throws Exception {
		when(discordWebhookClient.is_enabled()).thenReturn(false);

		post_order(1).andExpect(status().isCreated());

		verify(adminNotificationSseService, timeout(2000)).broadcast_order_accepted(any());
		verify(discordWebhookClient, after(300).never()).send_order_accepted(any());
	}

	@Test
	void business_exception_inside_transaction_is_not_swallowed() {
		// 알림 연결이 주문 실패를 성공으로 바꾸지 않는지 (기존 예외 그대로)
		try {
			orderService.create_order(new OrderCreateRequest(EMAIL, ADDRESS, "04524",
					List.of(new OrderItemRequest(999_999L, 1))));
		}
		catch (BusinessException expected) {
			assertThat(expected.getErrorCode().name()).isEqualTo("PRODUCT_NOT_FOUND");
		}
		verify(adminNotificationSseService, after(300).never()).broadcast_order_accepted(any());
	}

	private org.springframework.test.web.servlet.ResultActions post_order(int quantity) throws Exception {
		return mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
			.content(jsonMapper.writeValueAsString(request(quantity))));
	}

	private OrderCreateRequest request(int quantity) {
		return new OrderCreateRequest(EMAIL, ADDRESS, "04524", List.of(new OrderItemRequest(productId, quantity)));
	}

}
