package com.cafe.beanorder.notification.sse;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** 테스트용 SSE 클라이언트. 실제 HTTP 스트림을 줄 단위로 읽어 이벤트(event·id·data)로 모은다. */
final class SseTestClient implements AutoCloseable {

	final HttpResponse<InputStream> response;
	private final BlockingQueue<Map<String, String>> events = new LinkedBlockingQueue<>();
	private final CountDownLatch ended = new CountDownLatch(1);

	private SseTestClient(HttpResponse<InputStream> response) {
		this.response = response;
		if (response.statusCode() == 200) {
			Thread reader = new Thread(this::read_events, "sse-test-reader");
			reader.setDaemon(true);
			reader.start();
		}
		else {
			ended.countDown();
		}
	}

	static SseTestClient open(HttpClient httpClient, URI uri, String authorization) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri).header("Accept", "text/event-stream, application/json").GET();
		if (authorization != null) {
			builder.header("Authorization", authorization);
		}
		return new SseTestClient(httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream()));
	}

	/** 다음 이벤트 (heartbeat 포함). 시간 안에 없으면 null */
	Map<String, String> next(Duration timeout) throws InterruptedException {
		return events.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
	}

	/** 이름이 맞는 다음 이벤트까지 건너뛰며 기다린다. */
	Map<String, String> next_named(String eventName, Duration timeout) throws InterruptedException {
		long deadline = System.nanoTime() + timeout.toNanos();
		while (System.nanoTime() < deadline) {
			Map<String, String> event = next(Duration.ofNanos(Math.max(1, deadline - System.nanoTime())));
			if (event != null && eventName.equals(event.get("event"))) {
				return event;
			}
		}
		return null;
	}

	boolean await_end(Duration timeout) throws InterruptedException {
		return ended.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
	}

	String body_text() throws IOException {
		return new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
	}

	private void read_events() {
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
			Map<String, String> current = new HashMap<>();
			String line;
			while ((line = reader.readLine()) != null) {
				if (line.isEmpty()) {
					if (!current.isEmpty()) {
						events.add(current);
						current = new HashMap<>();
					}
					continue;
				}
				int colon = line.indexOf(':');
				if (colon == 0) {
					continue; // 주석
				}
				String field = colon < 0 ? line : line.substring(0, colon);
				String value = colon < 0 ? "" : line.substring(colon + 1);
				if (value.startsWith(" ")) {
					value = value.substring(1);
				}
				current.merge(field, value, (previous, next) -> previous + "\n" + next);
			}
		}
		catch (IOException exception) {
			// 테스트에서 연결을 닫으면 여기로 온다
		}
		finally {
			ended.countDown();
		}
	}

	@Override
	public void close() {
		try {
			response.body().close();
		}
		catch (IOException exception) {
			// 무시
		}
	}

}
