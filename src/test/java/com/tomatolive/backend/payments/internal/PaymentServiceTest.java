package com.tomatolive.backend.payments.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** The webhook end to end: only a genuine, new event changes an order. */
class PaymentServiceTest extends IntegrationTest {

	@Autowired
	WebhookSignature signature;

	private CurrentUser nancy;
	private UUID order;

	@BeforeEach
	void anUnpaidOrder() {
		nancy = insertUser(Role.CUSTOMER, null);
		order = insertOrder(insertOutlet(), nancy, "PLACED", null);
		jdbc.sql("UPDATE orders SET payment_status = 'PENDING'").update();
	}

	@Test
	void aGenuineEventMarksTheOrderPaid() throws Exception {
		send(event("evt_1", "payment.succeeded", "100")).andExpect(status().isOk());
		assertThat(paymentStatus()).isEqualTo("PAID");
		assertThat(orderColumn(order, "status")).isEqualTo("PLACED");
	}

	@Test
	void aForgedEventChangesNothing() throws Exception {
		String body = event("evt_1", "payment.succeeded", "100");
		String header = signature.sign(Instant.now().getEpochSecond(), "something else".getBytes());
		send(body, header).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("BAD_SIGNATURE"));
		mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		assertThat(paymentStatus()).isEqualTo("PENDING");
		assertThat(storedEvents()).isZero();
	}

	@Test
	void aReplayHasNoSecondEffect() throws Exception {
		send(event("evt_1", "payment.succeeded", "100")).andExpect(jsonPath("$.duplicate").value(false));
		moveOrder(nancy, order, "CANCELLED").andExpect(status().isOk());

		send(event("evt_1", "payment.succeeded", "100")).andExpect(status().isOk())
				.andExpect(jsonPath("$.duplicate").value(true));
		assertThat(paymentStatus()).isEqualTo("REFUND_PENDING");
	}

	@ParameterizedTest
	@ValueSource(strings = { "null", "[]", "5", "{", "{\"id\": \"a\\u0000b\", \"type\": \"ping\"}" })
	void aSignedBodyThatIsNoEventIsRefusedCleanly(String body) throws Exception {
		send(body).andExpect(status().isBadRequest());
		assertThat(storedEvents()).isZero();
	}

	@Test
	void parallelReplaysAreProcessedOnce() throws Exception {
		List<Callable<String>> calls = IntStream.range(0, 10).<Callable<String>>mapToObj(i -> () ->
				send(event("evt_1", "payment.succeeded", "100")).andReturn().getResponse().getContentAsString()).toList();
		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			assertThat(threads.invokeAll(calls).stream().map(f -> f.resultNow()))
					.filteredOn(answer -> answer.contains("\"duplicate\":false")).hasSize(1);
		}
		assertThat(storedEvents()).isEqualTo(1);
	}

	@Test
	void aWrongAmountIsRefusedAndACorrectedEventStillWorks() throws Exception {
		send(event("evt_1", "payment.succeeded", "1")).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("AMOUNT_MISMATCH"));
		assertThat(paymentStatus()).isEqualTo("PENDING");

		send(event("evt_1", "payment.succeeded", "100.00")).andExpect(status().isOk());
		assertThat(paymentStatus()).isEqualTo("PAID");
	}

	@Test
	void aFailedPaymentCancelsTheOrder() throws Exception {
		send(event("evt_1", "payment.failed", "100")).andExpect(status().isOk());
		assertThat(paymentStatus()).isEqualTo("FAILED");
		assertThat(orderColumn(order, "status")).isEqualTo("CANCELLED");
	}

	@Test
	void aLateFailureDoesNotUndoAPayment() throws Exception {
		send(event("evt_1", "payment.succeeded", "100"));
		send(event("evt_2", "payment.failed", "100")).andExpect(status().isOk());
		assertThat(paymentStatus()).isEqualTo("PAID");
		assertThat(orderColumn(order, "status")).isEqualTo("PLACED");
	}

	@Test
	void payingForACancelledOrderAsksForARefund() throws Exception {
		moveOrder(nancy, order, "CANCELLED").andExpect(status().isOk());
		send(event("evt_1", "payment.succeeded", "100")).andExpect(status().isOk());
		assertThat(orderColumn(order, "status")).isEqualTo("CANCELLED");
		assertThat(paymentStatus()).isEqualTo("REFUND_PENDING");
	}

	@Test
	void anUnknownEventTypeIsIgnored() throws Exception {
		send("{\"id\": \"evt_9\", \"type\": \"customer.created\", \"data\": {}}").andExpect(status().isOk());
		assertThat(paymentStatus()).isEqualTo("PENDING");
	}

	@Test
	void unusableEventsAreRefusedCleanly() throws Exception {
		send("not json").andExpect(status().isBadRequest());
		send("{\"type\": \"payment.succeeded\"}").andExpect(status().isBadRequest());
		send("{\"id\": \"evt_1\", \"type\": \"payment.succeeded\"}").andExpect(status().isBadRequest());
		send(event("evt_1", "payment.succeeded", "100").replace(order.toString(), UUID.randomUUID().toString()))
				.andExpect(status().isNotFound());
	}

	private String event(String id, String type, String amount) {
		return """
				{"id": "%s", "type": "%s", "data": {"order_id": "%s", "amount": %s}}""".formatted(id, type, order, amount);
	}

	private ResultActions send(String body) throws Exception {
		return send(body, signature.sign(Instant.now().getEpochSecond(), body.getBytes(StandardCharsets.UTF_8)));
	}

	private ResultActions send(String body, String header) throws Exception {
		return mvc.perform(post("/api/payments/webhook").header("X-Signature", header)
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private String paymentStatus() {
		return orderColumn(order, "payment_status");
	}

	private long storedEvents() {
		return jdbc.sql("SELECT count(*) FROM payment_events").query(Long.class).single();
	}

}
