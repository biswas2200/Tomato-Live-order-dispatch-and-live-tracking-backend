package com.tomatolive.backend.dispatch.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** What a rider can do with an offer, including the races. */
class OfferServiceTest extends IntegrationTest {

	@Autowired
	OfferExpiry expiry;

	@Autowired
	DispatchWorker worker;

	private UUID outlet;
	private CurrentUser nancy;
	private CurrentUser patrick;
	private UUID order;

	@BeforeEach
	void aReadyOrder() {
		outlet = insertOutlet();
		nancy = insertUser(Role.CUSTOMER, null);
		patrick = insertRider(outlet, 2);
		placeRider(patrick, 100);
		order = insertOrder(outlet, nancy, "READY", null);
	}

	@Test
	void listsLiveOffersInTheShapeOfTheBrief() throws Exception {
		UUID live = insertOffer(order, patrick, "OFFERED", 30);
		insertOffer(insertOrder(outlet, nancy, "READY", null), patrick, "OFFERED", 0);
		insertOffer(insertOrder(outlet, nancy, "READY", null), patrick, "DECLINED", 30);

		getAs(patrick, "/api/riders/" + patrick.id() + "/offers").andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(content().string("{\"offers\":[{\"offer_id\":\"%s\",\"order_id\":\"%s\"}]}".formatted(live, order)));
		getAs(insertRider(outlet, 2), "/api/riders/" + patrick.id() + "/offers").andExpect(status().isForbidden());
	}

	@Test
	void acceptingAssignsTheOrderAndTakesAPlace() throws Exception {
		UUID offer = insertOffer(order, patrick, "OFFERED", 30);

		accept(patrick, offer).andExpect(status().isOk()).andExpect(jsonPath("$.order_id").value(order.toString()))
				.andExpect(jsonPath("$.status").value("ACCEPTED"));

		assertThat(orderColumn(order, "rider_id")).isEqualTo(patrick.id().toString());
		assertThat(orderColumn(order, "status")).isEqualTo("READY");
		assertThat(activeCount(patrick)).isEqualTo(1);
	}

	@Test
	void acceptingAfterTheDeadlineIsRefusedEvenBeforeTheTimerRuns() throws Exception {
		UUID offer = insertOffer(order, patrick, "OFFERED", 0);

		accept(patrick, offer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OFFER_EXPIRED"));

		assertThat(orderColumn(order, "rider_id")).isNull();
		assertThat(activeCount(patrick)).isZero();
		expiry.expireDue();
		accept(patrick, offer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OFFER_EXPIRED"));
	}

	@Test
	void anotherRidersOfferCannotBeTaken() throws Exception {
		UUID offer = insertOffer(order, patrick, "OFFERED", 30);
		CurrentUser thief = insertRider(outlet, 2);
		accept(thief, offer).andExpect(status().isNotFound());
		postJson(thief, "/api/riders/" + patrick.id() + "/offers/" + offer + "/accept", "")
				.andExpect(status().isForbidden());
		accept(patrick, UUID.randomUUID()).andExpect(status().isNotFound());
	}

	@Test
	void acceptingTwiceAnswersTheSameAndCountsOnce() throws Exception {
		UUID offer = insertOffer(order, patrick, "OFFERED", 30);
		List<Callable<Integer>> calls = IntStream.range(0, 10).<Callable<Integer>>mapToObj(i -> () ->
				accept(patrick, offer).andReturn().getResponse().getStatus()).toList();

		assertThat(inParallel(calls)).containsOnly(200);
		accept(patrick, offer).andExpect(status().isOk());
		assertThat(activeCount(patrick)).isEqualTo(1);
	}

	@Test
	void aRiderNeverGetsMoreOrdersThanTheyCanCarry() throws Exception {
		List<UUID> offers = IntStream.range(0, 5)
				.mapToObj(i -> insertOffer(insertOrder(outlet, nancy, "READY", null), patrick, "OFFERED", 30)).toList();
		List<Callable<Integer>> calls = IntStream.range(0, 20).<Callable<Integer>>mapToObj(i -> () ->
				accept(patrick, offers.get(i % 5)).andReturn().getResponse().getStatus()).toList();

		assertThat(inParallel(calls)).containsOnly(200, 409);
		assertThat(activeCount(patrick)).isEqualTo(2);
		assertThat(jdbc.sql("SELECT count(*) FROM orders WHERE rider_id IS NOT NULL").query(Long.class).single())
				.isEqualTo(2);
		assertThat(jdbc.sql("SELECT count(*) FROM offers WHERE status = 'ACCEPTED'").query(Long.class).single())
				.isEqualTo(2);
	}

	@Test
	void acceptAgainstExpiryAlwaysHasOneWinner() throws Exception {
		int accepted = 0;
		for (int round = 0; round < 100; round++) {
			CurrentUser rider = insertRider(outlet, 1);
			UUID raced = insertOrder(outlet, nancy, "READY", null);
			UUID offer = insertOffer(raced, rider, "OFFERED", 30);
			jdbc.sql("UPDATE offers SET expires_at = clock_timestamp() + make_interval(secs => ?) WHERE id = ?")
					.params(0.002 * (round % 5), offer).update();

			inParallel(List.of(() -> accept(rider, offer).andReturn().getResponse().getStatus(), () -> {
				int closed = 0;
				while (closed == 0 && "OFFERED".equals(offerStatus(offer))) {
					closed = expiry.expireDue();
				}
				return closed;
			}));

			boolean won = "ACCEPTED".equals(offerStatus(offer));
			accepted += won ? 1 : 0;
			assertThat(offerStatus(offer)).isIn("ACCEPTED", "EXPIRED");
			assertThat(orderColumn(raced, "rider_id")).isEqualTo(won ? rider.id().toString() : null);
			assertThat(activeCount(rider)).isEqualTo(won ? 1 : 0);
			assertThat(jdbc.sql("SELECT count(*) FROM dispatch_jobs WHERE order_id = ?").param(raced)
					.query(Integer.class).single()).isEqualTo(won ? 0 : 1);
		}
		System.out.println("accept won " + accepted + " of 100 races");
	}

	@Test
	void decliningPassesTheOrderOnAtOnce() throws Exception {
		CurrentUser next = insertRider(outlet, 2);
		placeRider(next, 500);
		UUID offer = insertOffer(order, patrick, "OFFERED", 30);

		answer(patrick, offer, "decline").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DECLINED"));
		worker.runOnce();

		assertThat(jdbc.sql("SELECT rider_id FROM offers WHERE status = 'OFFERED'").query(UUID.class).single())
				.isEqualTo(next.id());
		accept(patrick, offer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OFFER_CLOSED"));
	}

	@Test
	void anOfferForACancelledOrderIsWithdrawn() throws Exception {
		UUID offer = insertOffer(order, patrick, "OFFERED", 30);
		cancel(order).andExpect(status().isOk());

		assertThat(offerStatus(offer)).isEqualTo("WITHDRAWN");
		accept(patrick, offer).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OFFER_CLOSED"));
		assertThat(activeCount(patrick)).isZero();
	}

	@Test
	void acceptAgainstCancelNeverLeaksAPlaceOrDeadlocks() throws Exception {
		for (int round = 0; round < 50; round++) {
			CurrentUser rider = insertRider(outlet, 1);
			UUID raced = insertOrder(outlet, nancy, "READY", null);
			UUID offer = insertOffer(raced, rider, "OFFERED", 30);

			List<Integer> answers = inParallel(List.of(
					() -> accept(rider, offer).andReturn().getResponse().getStatus(),
					() -> cancel(raced).andReturn().getResponse().getStatus()));

			assertThat(answers.get(0)).isIn(200, 409);
			assertThat(answers.get(1)).isEqualTo(200);
			assertThat(orderColumn(raced, "status")).isEqualTo("CANCELLED");
			assertThat(activeCount(rider)).isZero();
		}
	}

	private ResultActions accept(CurrentUser rider, UUID offer) throws Exception {
		return answer(rider, offer, "accept");
	}

	private ResultActions answer(CurrentUser rider, UUID offer, String verb) throws Exception {
		return postJson(rider, "/api/riders/" + rider.id() + "/offers/" + offer + "/" + verb, "");
	}

	private ResultActions cancel(UUID orderId) throws Exception {
		return postJson(insertUser(Role.ADMIN, null), "/api/orders/" + orderId + "/status",
				"{\"status\": \"CANCELLED\", \"reason\": \"test\"}");
	}

	private String offerStatus(UUID offer) {
		return jdbc.sql("SELECT status FROM offers WHERE id = ?").param(offer).query(String.class).single();
	}

	private static List<Integer> inParallel(List<Callable<Integer>> calls) throws Exception {
		List<Integer> answers = new ArrayList<>();
		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			for (var answer : threads.invokeAll(calls)) {
				answers.add(answer.get());
			}
		}
		return answers;
	}

}
