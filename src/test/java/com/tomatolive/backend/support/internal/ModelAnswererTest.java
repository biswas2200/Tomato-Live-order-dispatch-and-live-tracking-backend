package com.tomatolive.backend.support.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.PaymentStatus;
import com.tomatolive.backend.support.OrderFacts;
import com.tomatolive.backend.support.SupportAnswerer.Reply;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** The model may word an answer, but only from what the tools returned. A stand-in server plays the model. */
class ModelAnswererTest {

	private static final String ASKS_STATUS = call("get_order_status");
	private static final String FIXED = "Your food is ready and a rider is on the way to the outlet."
			+ " It should arrive in about 12 minutes.";

	private final Deque<String> answers = new ArrayDeque<>();
	private final List<String> requests = new ArrayList<>();
	private final List<String> keys = new ArrayList<>();
	private int httpStatus = 200;
	private long delayMillis;
	private HttpServer server;
	private ModelAnswerer answerer;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/v1/chat/completions", exchange -> {
			requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			keys.add(exchange.getRequestHeaders().getFirst("Authorization"));
			pause();
			byte[] body = (answers.isEmpty() ? "{}" : answers.poll()).getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(httpStatus, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		answerer = answerer("http://127.0.0.1:" + server.getAddress().getPort() + "/v1");
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	@Test
	void theModelCallsAToolAndWordsTheAnswer() {
		answers.add(ASKS_STATUS);
		answers.add(text("Good news! Your food is ready and your rider should reach you in about 12 minutes."));

		Reply reply = answerer.answer("mera khana kahan hai?", ready());

		assertThat(reply.text()).startsWith("Good news!");
		assertThat(reply.answeredBy()).isEqualTo("model");
		assertThat(reply.toolsUsed()).containsExactly("get_order_status");
		assertThat(keys).containsOnly("Bearer test-key");
		assertThat(requests.get(0)).contains("mera khana kahan hai?", "get_order_status", "get_delay_reason", "test-model")
				.doesNotContain("READY");
		assertThat(requests.get(1)).contains("READY", "arrives_in_minutes", "tool_call_id");
	}

	@Test
	void theDelayReasonComesFromItsOwnTool() {
		answers.add(call("get_delay_reason"));
		answers.add(text("Several riders could not take your order, sorry about that."));
		Reply reply = answerer.answer("why so late", facts(OrderStatus.READY, null, DelayLabel.NO_RIDER_AVAILABLE));
		assertThat(reply.toolsUsed()).containsExactly("get_delay_reason");
		assertThat(requests.get(1)).contains("NO_RIDER_AVAILABLE");
	}

	@Test
	void noPersonalIdsAreSent() {
		OrderFacts facts = ready();
		answers.add(ASKS_STATUS);
		answers.add(text("Your food is ready."));
		answerer.answer("where is it?", facts);
		assertThat(String.join("", requests)).doesNotContain(facts.order().id().toString())
				.doesNotContain(facts.order().customerId().toString())
				.doesNotContain(facts.order().riderId().toString());
	}

	@Test
	void anAnswerWithoutAToolCallIsNotUsed() {
		answers.add(text("Your food is ready."));
		assertFixed(answerer.answer("where is it?", ready()));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"Your order was delivered.",
			"Your order has been cancelled.",
			"Your order is on its way to you.",
			"The rider has picked up your food.",
			"It will arrive in 5 minutes.",
			"You will get a refund.",
			"The rider is stuck in traffic.",
			"" })
	void anInventedAnswerIsNotUsed(String invented) {
		answers.add(ASKS_STATUS);
		answers.add(text(invented));
		assertFixed(answerer.answer("where is it?", ready()));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			READY     | It has not been picked up yet.
			READY     | It hasn't been delivered yet, but your food is ready.
			READY     | It will be delivered in about 12 minutes.
			PICKED_UP | Your food was picked up and is on its way to you.
			DELIVERED | Your order was delivered.
			CANCELLED | Your order was cancelled.
			""")
	void trueAnswersAreUsed(OrderStatus status, String answer) {
		answers.add(ASKS_STATUS);
		answers.add(text(answer));
		Reply reply = answerer.answer("where is it?",
				facts(status, status == OrderStatus.READY ? Duration.ofMinutes(12) : null, null));
		assertThat(reply.text()).isEqualTo(answer);
	}

	@Test
	void aFalseDenialIsNotUsed() {
		answers.add(ASKS_STATUS);
		answers.add(text("Your order has not been delivered."));
		assertThat(answerer.answer("where is it?", facts(OrderStatus.DELIVERED, null, null)).answeredBy())
				.isEqualTo("template");
	}

	@Test
	void anUnknownToolOrEndlessToolCallsEndInTheFixedAnswer() {
		answers.add(call("cancel_order"));
		assertFixed(answerer.answer("where is it?", ready()));
		for (int i = 0; i < 10; i++) {
			answers.add(ASKS_STATUS);
		}
		requests.clear();
		assertFixed(answerer.answer("where is it?", ready()));
		assertThat(requests).hasSizeLessThanOrEqualTo(3);
	}

	@ParameterizedTest
	@ValueSource(strings = { "not json", "{}", "{\"choices\": []}", "null" })
	void aBrokenReplyEndsInTheFixedAnswer(String broken) {
		answers.add(broken);
		assertFixed(answerer.answer("where is it?", ready()));
	}

	@Test
	void afterAFailureTheModelIsLeftAloneForAWhile() {
		httpStatus = 429;
		assertFixed(answerer.answer("where is it?", ready()));
		assertFixed(answerer.answer("where is it?", ready()));
		assertThat(requests).hasSize(1);
	}

	@Test
	void aSlowModelIsNotWaitedFor() {
		delayMillis = 3000;
		Instant start = Instant.now();
		assertFixed(answerer.answer("where is it?", ready()));
		assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(2));
	}

	@Test
	void withoutSettingsNothingIsCalled() {
		assertFixed(answerer("").answer("where is it?", ready()));
		assertThat(requests).isEmpty();
	}

	@Test
	void theKeyIsNeverPrinted() {
		assertThat(new ModelProperties("http://x", "m", "secret-key", Duration.ofSeconds(1), Duration.ofSeconds(1)))
				.asString().doesNotContain("secret-key");
	}

	private static void assertFixed(Reply reply) {
		assertThat(reply).isEqualTo(new Reply(FIXED, "template", List.of()));
	}

	private static ModelAnswerer answerer(String url) {
		return new ModelAnswerer(new TemplateAnswerer(), new ModelProperties(url, "test-model", "test-key",
				Duration.ofSeconds(1), Duration.ofMinutes(1)), JsonMapper.builder().build());
	}

	private static OrderFacts ready() {
		return facts(OrderStatus.READY, Duration.ofMinutes(12), null);
	}

	private static OrderFacts facts(OrderStatus status, Duration eta, DelayLabel delay) {
		return new OrderFacts(new OrderView(UUID.randomUUID(), status, PaymentStatus.PAID, BigDecimal.TEN,
				UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), List.of(), null, null, null, Instant.now(), null,
				null, null, null, null), eta, delay);
	}

	private static String call(String tool) {
		return """
				{"choices": [{"message": {"role": "assistant", "content": null, "tool_calls": [
				 {"id": "call_1", "type": "function", "function": {"name": "%s", "arguments": "{}"}}]}}]}"""
				.formatted(tool);
	}

	private static String text(String content) {
		return "{\"choices\": [{\"message\": {\"role\": \"assistant\", \"content\": \"%s\"}}]}".formatted(content);
	}

	private void pause() {
		try {
			Thread.sleep(delayMillis);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

}
