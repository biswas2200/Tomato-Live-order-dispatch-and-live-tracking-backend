package com.tomatolive.backend.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;

/** The order state machine and who may use it. */
class OrderTransitionServiceTest extends IntegrationTest {

	private static final Set<String> LEGAL = Set.of("PLACED>ACCEPTED", "PLACED>CANCELLED", "ACCEPTED>READY",
			"ACCEPTED>CANCELLED", "READY>PICKED_UP", "READY>CANCELLED", "PICKED_UP>DELIVERED", "PICKED_UP>CANCELLED");

	@Autowired
	OrderAssignment assignment;

	@Autowired
	OrderCancellation cancellation;

	private UUID outlet;
	private CurrentUser nancy;
	private CurrentUser patrick;
	private CurrentUser staff;
	private CurrentUser admin;

	@BeforeEach
	void people() {
		outlet = insertOutlet();
		nancy = insertUser(Role.CUSTOMER, null);
		patrick = insertRider(outlet, 2);
		staff = insertUser(Role.OUTLET_STAFF, outlet);
		admin = insertUser(Role.ADMIN, null);
	}

	static Stream<Arguments> everyPair() {
		return Arrays.stream(OrderStatus.values())
				.flatMap(from -> Arrays.stream(OrderStatus.values()).map(to -> Arguments.of(from.name(), to.name())));
	}

	@ParameterizedTest(name = "{0} to {1}")
	@MethodSource("everyPair")
	void onlyLegalMovesHappen(String from, String to) throws Exception {
		UUID order = insertOrder(outlet, nancy, from, patrick);
		jdbc.sql("UPDATE orders SET eval = TRUE").update();

		var result = postJson(admin, "/api/orders/" + order + "/status",
				"{\"status\": \"%s\", \"reason\": \"test\"}".formatted(to));

		if (LEGAL.contains(from + ">" + to)) {
			result.andExpect(status().isOk()).andExpect(jsonPath("$.status").value(to));
			assertThat(orderColumn(order, "status")).isEqualTo(to);
			assertThat(orderColumn(order, to.toLowerCase() + "_at")).isNotNull();
		}
		else {
			result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ILLEGAL_TRANSITION"));
			assertThat(orderColumn(order, "status")).isEqualTo(from);
		}
	}

	@Test
	void anUnpaidOrderCannotBeAccepted() throws Exception {
		UUID order = insertOrder(outlet, nancy, "PLACED", null);
		jdbc.sql("UPDATE orders SET payment_status = 'PENDING'").update();

		moveOrder(admin, order, "ACCEPTED").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PAYMENT_REQUIRED"));
		moveOrder(staff, order, "ACCEPTED").andExpect(status().isNotFound());
		assertThat(orderColumn(order, "status")).isEqualTo("PLACED");
	}

	@Test
	void eachRoleMakesOnlyItsOwnMoves() throws Exception {
		UUID order = insertOrder(outlet, nancy, "PLACED", null);

		moveOrder(nancy, order, "ACCEPTED").andExpect(status().isForbidden());
		moveOrder(insertUser(Role.OUTLET_STAFF, insertOutlet()), order, "ACCEPTED").andExpect(status().isNotFound());
		moveOrder(patrick, order, "ACCEPTED").andExpect(status().isNotFound());
		moveOrder(staff, order, "ACCEPTED").andExpect(status().isOk());
		moveOrder(staff, order, "READY").andExpect(status().isOk());
		assertThat(assignment.assign(order, patrick.id())).isTrue();
		moveOrder(staff, order, "PICKED_UP").andExpect(status().isForbidden());
		moveOrder(insertRider(outlet, 2), order, "PICKED_UP").andExpect(status().isNotFound());
		moveOrder(patrick, order, "PICKED_UP").andExpect(status().isOk());
	}

	@Test
	void anOrderWithoutARiderCannotBePickedUp() throws Exception {
		moveOrder(admin, insertOrder(outlet, nancy, "READY", null), "PICKED_UP").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("NO_RIDER_ASSIGNED"));
	}

	@Test
	void customersCancelOnlyBeforeReady() throws Exception {
		moveOrder(nancy, insertOrder(outlet, nancy, "ACCEPTED", null), "CANCELLED").andExpect(status().isOk());
		moveOrder(nancy, insertOrder(outlet, nancy, "READY", null), "CANCELLED").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CANCELLATION_CLOSED"));
		moveOrder(staff, insertOrder(outlet, nancy, "READY", null), "CANCELLED").andExpect(status().isConflict());
	}

	@Test
	void operationsCancelAfterReadyOnlyWithAReason() throws Exception {
		UUID order = insertOrder(outlet, nancy, "READY", null);
		moveOrder(admin, order, "CANCELLED").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.reason").exists());
		postJson(admin, "/api/orders/" + order + "/status", "{\"status\": \"CANCELLED\", \"reason\": \"kitchen fire\"}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.cancel_reason").value("kitchen fire"));
	}

	@Test
	void deliveryNeedsTheOtpUnlessItIsATestOrder() throws Exception {
		UUID order = insertOrder(outlet, nancy, "PICKED_UP", patrick);
		moveOrder(patrick, order, "DELIVERED").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OTP_REQUIRED"));

		jdbc.sql("UPDATE orders SET eval = TRUE").update();
		moveOrder(patrick, order, "DELIVERED").andExpect(status().isOk());
	}

	@Test
	void closingAnOrderFreesTheRiderExactlyOnce() throws Exception {
		insertOrder(outlet, nancy, "PICKED_UP", patrick);
		UUID order = insertOrder(outlet, nancy, "PICKED_UP", patrick);
		jdbc.sql("UPDATE orders SET eval = TRUE").update();
		List<Callable<Integer>> calls = IntStream.range(0, 10).<Callable<Integer>>mapToObj(i -> () ->
				moveOrder(patrick, order, "DELIVERED").andReturn().getResponse().getStatus()).toList();

		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			assertThat(threads.invokeAll(calls).stream().map(f -> f.resultNow())).containsOnlyOnce(200);
		}
		assertThat(activeCount(patrick)).isEqualTo(1);
	}

	@Test
	void cancellingAPaidOrderAsksForARefund() throws Exception {
		UUID paid = insertOrder(outlet, nancy, "PLACED", null);
		moveOrder(nancy, paid, "CANCELLED").andExpect(jsonPath("$.payment_status").value("REFUND_PENDING"));

		UUID unpaid = insertOrder(outlet, nancy, "PLACED", null);
		jdbc.sql("UPDATE orders SET payment_status = 'PENDING' WHERE id = ?").param(unpaid).update();
		moveOrder(nancy, unpaid, "CANCELLED").andExpect(jsonPath("$.payment_status").value("PENDING"));
	}

	@Test
	void onlyOneRiderIsEverAssigned() {
		UUID order = insertOrder(outlet, nancy, "READY", null);
		List<UUID> riders = IntStream.range(0, 20).mapToObj(i -> insertRider(outlet, 2).id()).toList();
		assertThat(riders.parallelStream().filter(rider -> assignment.assign(order, rider)).count()).isEqualTo(1);
		assertThat(assignment.assign(insertOrder(outlet, nancy, "CANCELLED", null), riders.getFirst())).isFalse();
	}

	@Test
	void anOrderNobodyTookIsCancelledButAnAssignedOneIsNot() {
		UUID waiting = insertOrder(outlet, nancy, "READY", null);
		assertThat(cancellation.cancelUnfulfilled(waiting, "no rider found")).isTrue();
		assertThat(orderColumn(waiting, "status")).isEqualTo("CANCELLED");
		assertThat(orderColumn(waiting, "payment_status")).isEqualTo("REFUND_PENDING");

		UUID assigned = insertOrder(outlet, nancy, "READY", patrick);
		assertThat(cancellation.cancelUnfulfilled(assigned, "no rider found")).isFalse();
	}

	@Test
	void refusesAnUnknownStatus() throws Exception {
		moveOrder(admin, insertOrder(outlet, nancy, "PLACED", null), "FLYING").andExpect(status().isBadRequest());
	}

}
