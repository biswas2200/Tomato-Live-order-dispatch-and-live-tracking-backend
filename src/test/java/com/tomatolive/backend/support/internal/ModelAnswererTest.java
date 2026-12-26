package com.tomatolive.backend.support.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.PaymentStatus;
import com.tomatolive.backend.shared.RateLimitProperties.Limit;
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
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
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
	private static Boolean thinking;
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
		answerer = answerer(url());
	}

	private String url() {
		return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	@Test
	void theModelCallsAToolAndWordsTheAnswer() {
		answers.add(ASKS_STATUS);
		answers.add(text("Good news! Your food is ready and your rider should reach you in about 12 minutes."));

		Reply reply = answerer.answer("nancy", "mera khana kahan hai?", ready());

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
		Reply reply = answerer.answer("nancy", "why so late", facts(OrderStatus.READY, null, DelayLabel.NO_RIDER_AVAILABLE));
		assertThat(reply.toolsUsed()).containsExactly("get_delay_reason");
		assertThat(requests.get(1)).contains("NO_RIDER_AVAILABLE");
	}

	@Test
	void noPersonalIdsAreSent() {
		OrderFacts facts = ready();
		answers.add(ASKS_STATUS);
		answers.add(text("Your food is ready."));
		answerer.answer("nancy", "where is it?", facts);
		assertThat(String.join("", requests)).doesNotContain(facts.order().id().toString())
				.doesNotContain(facts.order().customerId().toString())
				.doesNotContain(facts.order().riderId().toString());
	}

	@Test
	void anAnswerWithoutAToolCallIsNotUsed() {
		answers.add(text("Your food is ready."));
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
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
			"It has not been picked up yet.",
			"Please be patient.",
			"" })
	void anInventedAnswerIsNotUsed(String invented) {
		answers.add(ASKS_STATUS);
		answers.add(text(invented));
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			READY     | Your food is ready. It has not been picked up yet.
			READY     | It hasn't been delivered yet, but your food is ready.
			READY     | It will be delivered in about 12 minutes.
			PICKED_UP | Your food was picked up and is on its way to you.
			DELIVERED | Your order was delivered.
			CANCELLED | Your order was cancelled.
			""")
	void trueAnswersAreUsed(OrderStatus status, String answer) {
		answers.add(ASKS_STATUS);
		answers.add(text(answer));
		Reply reply = answerer.answer("nancy", "where is it?",
				facts(status, status == OrderStatus.READY ? Duration.ofMinutes(12) : null, null));
		assertThat(reply.text()).isEqualTo(answer);
	}

	@Test
	void aFalseDenialIsNotUsed() {
		answers.add(ASKS_STATUS);
		answers.add(text("Your order has not been delivered."));
		assertThat(answerer.answer("nancy", "where is it?", facts(OrderStatus.DELIVERED, null, null)).answeredBy())
				.isEqualTo("template");
	}

	@Test
	void anUnknownToolOrEndlessToolCallsEndInTheFixedAnswer() {
		answers.add(call("cancel_order"));
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
		for (int i = 0; i < 10; i++) {
			answers.add(ASKS_STATUS);
		}
		requests.clear();
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
		assertThat(requests).hasSizeLessThanOrEqualTo(3);
	}

	@Test
	void thinkingIsSwitchedOffOnlyWhenTheSettingSaysSo() {
		try {
			for (Boolean setting : java.util.Arrays.asList(null, false)) {
				thinking = setting;
				answers.add(ASKS_STATUS);
				answers.add(text("Your food is ready."));
				answerer(url()).answer("nancy", "where is it?", ready());
			}
		}
		finally {
			thinking = null;
		}
		assertThat(requests.subList(0, 2)).noneMatch(request -> request.contains("chat_template_kwargs"));
		assertThat(requests.subList(2, 4))
				.allMatch(request -> request.contains("\"chat_template_kwargs\":{\"enable_thinking\":false}"));
	}

	@Test
	void theLastCallMustAnswerInsteadOfRepeatingATool() {
		answers.add(ASKS_STATUS);
		answers.add(ASKS_STATUS);
		answers.add(text("Your food is ready."));
		Reply reply = answerer.answer("nancy", "where is it?", ready());
		assertThat(reply.toolsUsed()).containsExactly("get_order_status");
		assertThat(requests.get(0)).contains("\"tool_choice\":\"required\"");
		assertThat(requests.get(1)).contains("\"tool_choice\":\"auto\"");
		assertThat(requests.get(2)).contains("\"tool_choice\":\"none\"");
	}

	@ParameterizedTest
	@ValueSource(strings = { "not json", "{}", "{\"choices\": []}", "null" })
	void aBrokenReplyEndsInTheFixedAnswer(String broken) {
		answers.add(broken);
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
	}

	@Test
	void afterAFailureTheModelIsLeftAloneForAWhile() {
		httpStatus = 429;
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
		assertThat(requests).hasSize(1);
	}

	@Test
	void aSlowModelIsNotWaitedFor() {
		delayMillis = 3000;
		Instant start = Instant.now();
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
		assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(2));
	}

	@Test
	void withoutSettingsNothingIsCalled() {
		assertFixed(answerer("").answer("nancy", "where is it?", ready()));
		assertThat(requests).isEmpty();
	}

	@Test
	void aRepeatedQuestionNeedsNoCall() {
		answers.add(ASKS_STATUS);
		answers.add(text("Your food is ready."));
		Reply first = answerer.answer("nancy", "Where is my order?", ready());
		Reply again = answerer.answer("patrick", "  where is  my ORDER ", ready());
		assertThat(requests).hasSize(2);
		assertThat(first.cached()).isFalse();
		assertThat(again).isEqualTo(new Reply("Your food is ready.", "model", List.of("get_order_status"), true));
	}

	@Test
	void anyChangedFactIsANewQuestion() {
		List<OrderFacts> all = List.of(facts(OrderStatus.READY, null, null), facts(OrderStatus.PICKED_UP, null, null),
				facts(OrderStatus.READY, Duration.ofMinutes(5), null), facts(OrderStatus.READY, Duration.ofMinutes(6), null),
				facts(OrderStatus.READY, null, DelayLabel.PICKUP_DELAY));
		for (OrderFacts facts : all) {
			answers.add(ASKS_STATUS);
			answers.add(text("Thanks for asking."));
			answerer.answer("person " + facts.order().id(), "where is it?", facts);
		}
		assertThat(requests).hasSize(2 * all.size());
	}

	@Test
	void peopleAskingTheSameAtOnceShareOneAnswer() throws Exception {
		delayMillis = 200;
		answers.add(ASKS_STATUS);
		answers.add(text("Your food is ready."));
		List<Callable<Reply>> calls = IntStream.range(0, 20)
				.<Callable<Reply>>mapToObj(i -> () -> answerer.answer("person " + i, "where is it?", ready())).toList();
		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			assertThat(threads.invokeAll(calls).stream().map(f -> f.resultNow()))
					.allMatch(reply -> reply.text().equals("Your food is ready."))
					.filteredOn(reply -> !reply.cached()).hasSize(1);
		}
		assertThat(requests).hasSize(2);
	}

	@Test
	void aRefusedAnswerIsNotAskedForAgain() {
		answers.add(ASKS_STATUS);
		answers.add(text("Your order was delivered."));
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
		assertFixed(answerer.answer("nancy", "where is it?", ready()));
		assertThat(requests).hasSize(2);
	}

	@Test
	void rememberedAnswersWorkWhileTheProviderIsDown() {
		answers.add(ASKS_STATUS);
		answers.add(text("Your food is ready."));
		answerer.answer("nancy", "where is it?", ready());
		httpStatus = 500;
		assertFixed(answerer.answer("nancy", "where is my food?", ready()));
		assertThat(answerer.answer("nancy", "where is it?", ready()).answeredBy()).isEqualTo("model");
	}

	@Test
	void aPersonOverTheLimitGetsFixedAnswersAndOthersDoNot() {
		for (int i = 0; i < 5; i++) {
			answers.add(ASKS_STATUS);
			answers.add(text("Your food is ready."));
		}
		for (int i = 0; i < 3; i++) {
			assertThat(answerer.answer("nancy", "where is it? " + i, ready()).answeredBy()).isEqualTo("model");
		}
		assertFixed(answerer.answer("nancy", "where is it? 3", ready()));
		assertThat(answerer.answer("nancy", "where is it? 0", ready()).cached()).isTrue();
		assertThat(answerer.answer("patrick", "where is it? 4", ready()).answeredBy()).isEqualTo("model");
	}

	@Test
	void usageIsCounted() {
		answers.add(ASKS_STATUS.replaceFirst("\\{", "{\"usage\": {\"prompt_tokens\": 300, \"completion_tokens\": 20}, "));
		answers.add(text("Your food is ready.").replaceFirst("\\{",
				"{\"usage\": {\"prompt_tokens\": 400, \"completion_tokens\": 30}, "));
		answerer.answer("nancy", "where is it?", ready());
		answerer.answer("nancy", "where is it?", ready());
		assertThat(answerer.usage()).hasToString(
				"asked=1 remembered=1 limited=0 refused=0 failed=0 calls=2 input_tokens=700 output_tokens=50");
	}

	@Test
	void theKeyIsNeverPrinted() {
		assertThat(properties("http://x", "secret-key"))
				.asString().doesNotContain("secret-key");
	}

	private static void assertFixed(Reply reply) {
		assertThat(reply).isEqualTo(new Reply(FIXED, "template", List.of(), false));
	}

	private static ModelAnswerer answerer(String url) {
		return new ModelAnswerer(new TemplateAnswerer(), properties(url, "test-key"), JsonMapper.builder().build());
	}

	private static ModelProperties properties(String url, String key) {
		return new ModelProperties(url, "test-model", key, Duration.ofSeconds(1), Duration.ofMinutes(1),
				Duration.ofMinutes(10), 100, new Limit(3, Duration.ofHours(1)), thinking);
	}

	private static OrderFacts ready() {
		return facts(OrderStatus.READY, Duration.ofMinutes(12), null);
	}

	private static OrderFacts facts(OrderStatus status, Duration eta, DelayLabel delay) {
		return new OrderFacts(new OrderView(UUID.randomUUID(), status, PaymentStatus.PAID, BigDecimal.TEN,
				UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), List.of(), null, null, null, Instant.now(), null,
				null, null, null, null, null), eta, delay);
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
