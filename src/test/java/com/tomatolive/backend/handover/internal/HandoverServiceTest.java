package com.tomatolive.backend.handover.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.handover.OtpIssued;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/** The delivery code: issued on pickup, proves the handover. */
@RecordApplicationEvents
class HandoverServiceTest extends IntegrationTest {

	@Autowired
	ApplicationEvents events;

	private CurrentUser nancy;
	private CurrentUser patrick;
	private UUID outlet;
	private UUID order;

	@BeforeEach
	void patrickPicksUp() throws Exception {
		outlet = insertOutlet();
		nancy = insertUser(Role.CUSTOMER, null);
		patrick = insertRider(outlet, 2);
		order = insertOrder(outlet, nancy, "READY", patrick);
		moveOrder(patrick, order, "PICKED_UP").andExpect(status().isOk());
	}

	@Test
	void pickupIssuesASixDigitCodeAndStoresOnlyItsHash() {
		assertThat(code()).matches("\\d{6}");
		assertThat(jdbc.sql("SELECT otp_hash FROM delivery_otps").query(String.class).single())
				.hasSize(64).doesNotContain(code());
		assertThat(jdbc.sql("SELECT EXTRACT(EPOCH FROM expires_at - issued_at) FROM delivery_otps")
				.query(Integer.class).single()).isEqualTo(900);
	}

	@Test
	void theRightCodeDeliversAndFreesTheRider() throws Exception {
		deliver(patrick, code()).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DELIVERED"));
		assertThat(activeCount(patrick)).isZero();
		assertThat(jdbc.sql("SELECT used_at IS NOT NULL FROM delivery_otps").query(Boolean.class).single()).isTrue();
		deliver(patrick, code()).andExpect(status().isConflict());
		assertThat(activeCount(patrick)).isZero();
	}

	@Test
	void theThirdTryMayStillBeRight() throws Exception {
		deliver(patrick, wrongCode()).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("WRONG_OTP"));
		deliver(patrick, wrongCode()).andExpect(status().isUnprocessableContent());
		deliver(patrick, code()).andExpect(status().isOk());
	}

	@Test
	void threeWrongTriesLockTheCode() throws Exception {
		for (int i = 0; i < 3; i++) {
			deliver(patrick, wrongCode()).andExpect(status().isUnprocessableContent());
		}
		deliver(patrick, code()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OTP_LOCKED"));
		assertThat(orderColumn(order, "status")).isEqualTo("PICKED_UP");
	}

	@Test
	void parallelGuessesGetOnlyThreeTries() throws Exception {
		String wrong = wrongCode();
		List<Callable<Integer>> calls = IntStream.range(0, 20).<Callable<Integer>>mapToObj(i -> () ->
				deliver(patrick, wrong).andReturn().getResponse().getStatus()).toList();
		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			assertThat(threads.invokeAll(calls).stream().map(f -> f.resultNow()).filter(s -> s == 422)).hasSize(3);
		}
	}

	@Test
	void anOldCodeIsRefused() throws Exception {
		jdbc.sql("UPDATE delivery_otps SET expires_at = now()").update();
		deliver(patrick, code()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OTP_EXPIRED"));
	}

	@Test
	void onlyTheAssignedRiderMayDeliver() throws Exception {
		deliver(insertRider(outlet, 2), code()).andExpect(status().isNotFound());
		deliver(nancy, code()).andExpect(status().isForbidden());
	}

	@Test
	void refusesACodeThatIsNotSixDigits() throws Exception {
		for (String bad : List.of("12345", "1234567", "abcdef", "")) {
			deliver(patrick, bad).andExpect(status().isBadRequest());
		}
		assertThat(jdbc.sql("SELECT attempts FROM delivery_otps").query(Integer.class).single()).isZero();
	}

	@Test
	void aResendReplacesTheCodeAndResetsTheTries() throws Exception {
		for (int i = 0; i < 3; i++) {
			deliver(patrick, wrongCode());
		}
		String old = code();
		resend(nancy).andExpect(status().isOk()).andExpect(jsonPath("$.resends_left").value(2));
		if (!old.equals(code())) {
			deliver(patrick, old).andExpect(status().isUnprocessableContent());
		}
		deliver(patrick, code()).andExpect(status().isOk());
	}

	@Test
	void theFourthResendIsRefused() throws Exception {
		for (int i = 0; i < 3; i++) {
			resend(nancy).andExpect(status().isOk());
		}
		resend(nancy).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESEND_LIMIT"));
	}

	@Test
	void onlyTheCustomerMayAskAndOnlyOnTheWay() throws Exception {
		resend(patrick).andExpect(status().isForbidden());
		resend(insertUser(Role.CUSTOMER, null)).andExpect(status().isNotFound());
		deliver(patrick, code());
		resend(nancy).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ON_THE_WAY"));
	}

	private ResultActions deliver(CurrentUser user, String otp) throws Exception {
		return postJson(user, "/api/orders/" + order + "/deliver", "{\"otp\": \"" + otp + "\"}");
	}

	private ResultActions resend(CurrentUser user) throws Exception {
		return postJson(user, "/api/orders/" + order + "/handover-otp/resend", "");
	}

	/** The newest code, taken on its way to the customer's stream. */
	private String code() {
		return events.stream(OtpIssued.class).reduce((first, last) -> last).orElseThrow().code();
	}

	private String wrongCode() {
		return code().equals("000000") ? "000001" : "000000";
	}

}
