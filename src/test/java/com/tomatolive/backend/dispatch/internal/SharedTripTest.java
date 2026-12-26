package com.tomatolive.backend.dispatch.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.ResultActions;

/** Two orders on one route to one rider. Patrick already has an order to collect, 3 km north of the outlet. */
class SharedTripTest extends IntegrationTest {

	@Autowired
	DispatchWorker worker;

	private UUID outlet;
	private CurrentUser nancy;
	private CurrentUser staff;
	private CurrentUser admin;
	private CurrentUser patrick;
	private CurrentUser nearest;
	private UUID first;

	@BeforeEach
	void patrickIsOnHisWayToTheOutlet() {
		outlet = insertOutlet();
		nancy = insertUser(Role.CUSTOMER, null);
		staff = insertUser(Role.OUTLET_STAFF, outlet);
		admin = insertUser(Role.ADMIN, null);
		nearest = insertRider(outlet, 2);
		placeRider(nearest, 100);
		patrick = insertRider(outlet, 2);
		placeRider(patrick, 1500);
		first = orderTo(3000, "READY", patrick);
	}

	@Test
	void theRiderAlreadyGoingThatWayIsAskedFirst() throws Exception {
		assertThat(offeredAfterReady(3500)).isEqualTo(patrick.id());
	}

	@ParameterizedTest
	@ValueSource(strings = { "opposite direction", "already picked up", "no address", "another outlet", "offline", "full",
			"two open orders", "too far away" })
	void otherwiseTheNearestRiderIsAsked(String reason) throws Exception {
		int metresNorth = 3500;
		switch (reason) {
			case "opposite direction" -> metresNorth = -3500;
			case "already picked up" -> jdbc.sql("UPDATE orders SET status = 'PICKED_UP'").update();
			case "no address" -> jdbc.sql("UPDATE orders SET dropoff_point = NULL").update();
			case "another outlet" -> {
				UUID other = insertOutlet();
				jdbc.sql("UPDATE outlets SET fleet_id = (SELECT fleet_id FROM outlets WHERE id = ?) WHERE id = ?")
						.params(outlet, other).update();
				jdbc.sql("UPDATE orders SET outlet_id = ?").param(other).update();
			}
			case "offline" -> jdbc.sql("UPDATE rider_locations SET last_seen_at = now() - interval '61 seconds' WHERE rider_id = ?")
					.param(patrick.id()).update();
			case "full" -> jdbc.sql("UPDATE riders SET capacity = 1 WHERE id = ?").param(patrick.id()).update();
			case "two open orders" -> {
				jdbc.sql("UPDATE riders SET capacity = 3 WHERE id = ?").param(patrick.id()).update();
				orderTo(3000, "READY", patrick);
			}
			default -> jdbc.sql("""
					UPDATE rider_locations SET position = ST_Project(position, 6000, 0) WHERE rider_id = ?
					""").param(patrick.id()).update();
		}
		assertThat(offeredAfterReady(metresNorth)).isEqualTo(nearest.id());
	}

	@ParameterizedTest
	@ValueSource(ints = { 3500, 2000 })
	void acceptingMakesOneTripWithTheNearerCustomerFirst(int metresNorth) throws Exception {
		UUID second = orderTo(metresNorth, "READY", null);
		accept(second).andExpect(status().isOk());

		assertThat(orderColumn(first, "trip_id")).isNotNull().isEqualTo(orderColumn(second, "trip_id"));
		boolean firstIsNearer = metresNorth > 3000;
		assertThat(orderColumn(first, "trip_stop")).isEqualTo(firstIsNearer ? "1" : "2");
		getAs(patrick, "/api/orders/" + second).andExpect(jsonPath("$.trip.stop").value(firstIsNearer ? 2 : 1))
				.andExpect(jsonPath("$.trip.stops").value(2))
				.andExpect(jsonPath("$.trip.id").value(orderColumn(first, "trip_id")));
	}

	@Test
	void anOrderAcceptedAfterTheFirstWasPickedUpIsATripOfItsOwn() throws Exception {
		UUID second = orderTo(3500, "READY", null);
		moveOrder(patrick, first, "PICKED_UP").andExpect(status().isOk());
		accept(second).andExpect(status().isOk());
		assertThat(orderColumn(second, "trip_id")).isNull();
		assertThat(activeCount(patrick)).isEqualTo(2);
	}

	@Test
	void aFreshTripReplacesTheOneWhosePartnerWasCancelled() throws Exception {
		UUID second = orderTo(3500, "READY", null);
		accept(second).andExpect(status().isOk());
		cancel(second);
		UUID third = orderTo(3200, "READY", null);
		accept(third).andExpect(status().isOk());
		assertThat(orderColumn(first, "trip_id")).isEqualTo(orderColumn(third, "trip_id"))
				.isNotEqualTo(orderColumn(second, "trip_id"));
	}

	@Test
	void acceptingWhileTheFirstOrderIsCancelledOrPickedUpNeverBlocks() throws Exception {
		for (int round = 0; round < 40; round++) {
			boolean cancelled = round % 2 == 0;
			UUID second = orderTo(3500, "READY", null);
			UUID offer = insertOffer(second, patrick, "OFFERED", 30);
			UUID current = first;
			race(() -> acceptOffer(offer).andReturn().getResponse().getStatus(), () -> cancelled ? cancel(current)
					: moveOrder(patrick, current, "PICKED_UP").andReturn().getResponse().getStatus());

			assertThat(orderColumn(second, "rider_id")).isEqualTo(patrick.id().toString());
			assertThat(activeCount(patrick)).isEqualTo(openOrders(patrick)).isEqualTo(cancelled ? 1 : 2);
			jdbc.sql("TRUNCATE orders CASCADE").update();
			jdbc.sql("UPDATE riders SET active_count = 0").update();
			first = orderTo(3000, "READY", patrick);
		}
	}

	@Test
	void manyOrdersReadyAtOnceNeverFillARiderBeyondCapacity() throws Exception {
		for (int i = 0; i < 20; i++) {
			moveOrder(staff, orderTo(3000 + 50 * i, "ACCEPTED", null), "READY").andExpect(status().isOk());
		}
		race(IntStream.range(0, 8).<Callable<Integer>>mapToObj(i -> () -> {
			int handled = 0;
			while (worker.runOnce()) {
				handled++;
			}
			return handled;
		}).toList());
		List<UUID> offers = jdbc.sql("SELECT id FROM offers WHERE rider_id = ?").param(patrick.id()).query(UUID.class).list();
		assertThat(offers).as("one place was left").hasSize(1);
		acceptOffer(offers.getFirst()).andExpect(status().isOk());
		assertThat(activeCount(patrick)).isEqualTo(2);
	}

	@Test
	void theDatabaseRefusesAnImpossibleTrip() {
		UUID second = orderTo(3500, "READY", null);
		for (String change : List.of("trip_id = gen_random_uuid()", "trip_stop = 1",
				"trip_id = gen_random_uuid(), trip_stop = 3")) {
			assertThatThrownBy(() -> jdbc.sql("UPDATE orders SET " + change + " WHERE id = ?").param(second).update())
					.as(change).isInstanceOf(DataIntegrityViolationException.class);
		}
		assertThatThrownBy(() -> jdbc.sql("UPDATE orders SET trip_stop = 1, trip_id = ?").param(UUID.randomUUID()).update())
				.as("one stop twice").isInstanceOf(DataIntegrityViolationException.class);
	}

	private UUID offeredAfterReady(int metresNorth) throws Exception {
		UUID order = orderTo(metresNorth, "ACCEPTED", null);
		moveOrder(staff, order, "READY").andExpect(status().isOk());
		worker.runOnce();
		return jdbc.sql("SELECT rider_id FROM offers WHERE order_id = ?").param(order).query(UUID.class).single();
	}

	private UUID orderTo(int metresNorth, String status, CurrentUser rider) {
		UUID order = insertOrder(outlet, nancy, status, rider);
		jdbc.sql("""
				UPDATE orders SET dropoff_point =
				    ST_Project(ST_SetSRID(ST_MakePoint(77.5946, 12.9716), 4326)::geography, ?, ?) WHERE id = ?
				""").params(Math.abs(metresNorth), metresNorth < 0 ? Math.PI : 0, order).update();
		return order;
	}

	private ResultActions accept(UUID order) throws Exception {
		return acceptOffer(insertOffer(order, patrick, "OFFERED", 30));
	}

	private ResultActions acceptOffer(UUID offer) throws Exception {
		return postJson(patrick, "/api/riders/" + patrick.id() + "/offers/" + offer + "/accept", "");
	}

	private int cancel(UUID order) throws Exception {
		return postJson(admin, "/api/orders/" + order + "/status", "{\"status\": \"CANCELLED\", \"reason\": \"test\"}")
				.andReturn().getResponse().getStatus();
	}

	private int openOrders(CurrentUser rider) {
		return jdbc.sql("SELECT count(*) FROM orders WHERE rider_id = ? AND status IN ('READY', 'PICKED_UP')")
				.param(rider.id()).query(Integer.class).single();
	}

	@SafeVarargs
	private static void race(Callable<Integer>... actions) throws Exception {
		race(List.of(actions)).forEach(status -> assertThat(status).isEqualTo(200));
	}

	private static List<Integer> race(List<Callable<Integer>> actions) throws Exception {
		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			return threads.invokeAll(actions).stream().map(done -> done.resultNow()).toList();
		}
	}

}
