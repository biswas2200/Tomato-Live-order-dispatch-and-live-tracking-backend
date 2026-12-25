package com.tomatolive.backend.dispatch.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** From READY to an offer, one step at a time. The background loops are off here. */
class DispatchWorkerTest extends IntegrationTest {

	@Autowired
	DispatchWorker worker;

	@Autowired
	OfferExpiry expiry;

	@Autowired
	DeadlineSource deadlines;

	@Autowired
	TransactionTemplate transactions;

	private UUID outlet;
	private CurrentUser nancy;
	private CurrentUser staff;

	@BeforeEach
	void people() {
		outlet = insertOutlet();
		nancy = insertUser(Role.CUSTOMER, null);
		staff = insertUser(Role.OUTLET_STAFF, outlet);
	}

	@Test
	void readyAndItsJobAreSavedTogether() throws Exception {
		UUID order = makeReady();
		assertThat(pendingJobs()).isEqualTo(1);
		assertThat(orderColumn(order, "status")).isEqualTo("READY");
	}

	@Test
	void ifTheJobCannotBeSavedTheOrderIsNotReadyEither() throws Exception {
		UUID order = insertOrder(outlet, nancy, "ACCEPTED", null);
		jdbc.sql("ALTER TABLE dispatch_jobs RENAME TO dispatch_jobs_hidden").update();
		try {
			moveOrder(staff, order, "READY").andExpect(status().isInternalServerError());
		}
		finally {
			jdbc.sql("ALTER TABLE dispatch_jobs_hidden RENAME TO dispatch_jobs").update();
		}
		assertThat(orderColumn(order, "status")).isEqualTo("ACCEPTED");
	}

	@Test
	void offersTheOrderForThirtySeconds() throws Exception {
		CurrentUser rider = riderAt(200);
		UUID order = makeReady();

		assertThat(worker.runOnce()).isTrue();

		assertThat(offeredTo(order)).containsExactly(rider.id());
		assertThat(jdbc.sql("SELECT EXTRACT(EPOCH FROM expires_at - now()) FROM offers").query(Double.class).single())
				.isBetween(28.0, 30.0);
		assertThat(activeCount(rider)).as("an offer alone takes no place").isZero();
		assertThat(worker.runOnce()).as("nothing left to do").isFalse();
	}

	@Test
	void eightWorkersGiveEachOrderExactlyOneOffer() throws Exception {
		List<CurrentUser> riders = IntStream.range(0, 30).mapToObj(i -> riderAt(100 + i)).toList();
		for (int i = 0; i < 50; i++) {
			makeReady();
		}
		List<Callable<Void>> workers = IntStream.range(0, 8).<Callable<Void>>mapToObj(i -> () -> {
			while (worker.runOnce()) {
				Thread.onSpinWait();
			}
			return null;
		}).toList();
		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			for (var done : threads.invokeAll(workers)) {
				done.get();
			}
		}
		assertThat(jdbc.sql("SELECT count(*) FROM offers").query(Long.class).single()).isEqualTo(50);
		assertThat(jdbc.sql("SELECT count(DISTINCT order_id) FROM offers").query(Long.class).single()).isEqualTo(50);
		assertThat(jdbc.sql("SELECT max(n) FROM (SELECT count(*) AS n FROM offers GROUP BY rider_id) x")
				.query(Long.class).single()).isLessThanOrEqualTo(2);
		assertThat(riders).hasSize(30);
	}

	@Test
	void usesAPingThatArrivedJustBeforeReady() throws Exception {
		riderAt(500);
		CurrentUser closer = riderAt(3000);
		postJson(closer, "/api/riders/" + closer.id() + "/location", "{\"lat\": 12.9717, \"lng\": 77.5946}")
				.andExpect(status().isAccepted());
		UUID order = makeReady();

		worker.runOnce();

		assertThat(offeredTo(order)).containsExactly(closer.id());
	}

	@Test
	void anOrderCancelledBeforeItsJobRunsGetsNoOffer() throws Exception {
		riderAt(200);
		UUID order = makeReady();
		postJson(insertUser(Role.ADMIN, null), "/api/orders/" + order + "/status",
				"{\"status\": \"CANCELLED\", \"reason\": \"test\"}").andExpect(status().isOk());

		worker.runOnce();

		assertThat(offeredTo(order)).isEmpty();
		assertThat(pendingJobs()).isZero();
	}

	@Test
	void widensTheSearchWhenNobodyIsNear() throws Exception {
		CurrentUser far = riderAt(6000);
		UUID order = makeReady();

		worker.runOnce();
		assertThat(offeredTo(order)).isEmpty();
		assertThat(worker.runOnce()).as("the next search waits 10 seconds").isFalse();
		assertThat(jdbc.sql("SELECT radius_m FROM dispatch_jobs WHERE status = 'PENDING'").query(Integer.class).single())
				.isEqualTo(7500);

		skipTheWait();
		worker.runOnce();
		assertThat(offeredTo(order)).containsExactly(far.id());
	}

	@Test
	void theSearchNeverGrowsPastItsLimit() throws Exception {
		makeReady();
		for (int i = 0; i < 6; i++) {
			worker.runOnce();
			skipTheWait();
		}
		assertThat(jdbc.sql("SELECT radius_m FROM dispatch_jobs").query(Integer.class).single()).isEqualTo(15000);
	}

	@Test
	void afterFiveMinutesWithoutARiderTheOrderIsCancelledAndRefunded() throws Exception {
		UUID order = makeReady();
		jdbc.sql("UPDATE orders SET ready_at = now() - interval '301 seconds'").update();

		worker.runOnce();

		assertThat(orderColumn(order, "status")).isEqualTo("CANCELLED");
		assertThat(orderColumn(order, "payment_status")).isEqualTo("REFUND_PENDING");
		assertThat(orderColumn(order, "cancel_reason")).isEqualTo("no rider available");
		assertThat(pendingJobs()).isZero();
	}

	@Test
	void anExpiredOfferGoesToTheNextRider() throws Exception {
		CurrentUser first = riderAt(200);
		CurrentUser second = riderAt(400);
		UUID order = makeReady();
		worker.runOnce();
		assertThat(expiry.expireDue()).as("still open").isZero();

		jdbc.sql("UPDATE offers SET expires_at = now()").update();
		assertThat(expiry.expireDue()).isEqualTo(1);
		worker.runOnce();

		assertThat(offeredTo(order)).containsExactly(first.id(), second.id());
		assertThat(jdbc.sql("SELECT status FROM offers ORDER BY created_at").query(String.class).list())
				.containsExactly("EXPIRED", "OFFERED");
	}

	@Test
	void aRiderAnotherWorkerIsHandlingIsSkippedWithoutWaiting() throws Exception {
		CurrentUser busy = riderAt(200);
		CurrentUser next = riderAt(400);
		UUID order = makeReady();

		whileLocked(busy, () -> {
			CompletableFuture<Boolean> work = CompletableFuture.supplyAsync(worker::runOnce);
			assertThat(work).succeedsWithin(Duration.ofSeconds(3)).isEqualTo(true);
		});

		assertThat(offeredTo(order)).containsExactly(next.id());
	}

	@Test
	void choosingARiderSurvivesPingsAndAcceptsAtTheSameMoment() throws Exception {
		IntStream.range(0, 10).forEach(i -> riderAt(200 + i));
		for (int i = 0; i < 150; i++) {
			makeReady();
		}
		AtomicBoolean busy = new AtomicBoolean(true);
		AtomicInteger jobsHandled = new AtomicInteger();
		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			for (int thread = 0; thread < 4; thread++) {
				threads.submit(() -> {
					while (busy.get()) {
						jdbc.sql("UPDATE rider_locations SET last_seen_at = now()").update();
						// One at a time: two statements that each change every rider could
						// block each other in a circle, which the application never does.
						synchronized (busy) {
							jdbc.sql("UPDATE riders SET active_count = 1 - active_count").update();
						}
						jdbc.sql("DELETE FROM offers").update();
					}
				});
			}
			List<Callable<Integer>> workers = IntStream.range(0, 4).<Callable<Integer>>mapToObj(i -> () -> {
				while (worker.runOnce()) {
					jobsHandled.incrementAndGet();
				}
				return jobsHandled.get();
			}).toList();
			try {
				for (var result : threads.invokeAll(workers)) {
					assertThat(result).succeedsWithin(Duration.ofSeconds(1));
				}
			}
			finally {
				busy.set(false);
			}
		}
		assertThat(jobsHandled.get()).as("every order was looked at").isGreaterThanOrEqualTo(150);
	}

	@Test
	void theOnlyRiderIsWaitedForInsteadOfGivingUp() throws Exception {
		CurrentUser only = riderAt(200);
		UUID order = makeReady();
		jdbc.sql("UPDATE orders SET ready_at = now() - interval '301 seconds'").update();
		AtomicReference<CompletableFuture<Boolean>> work = new AtomicReference<>();

		whileLocked(only, () -> {
			work.set(CompletableFuture.supplyAsync(worker::runOnce));
			assertThat(work.get()).failsWithin(Duration.ofMillis(500));
		});

		assertThat(work.get()).succeedsWithin(Duration.ofSeconds(3)).isEqualTo(true);
		assertThat(offeredTo(order)).containsExactly(only.id());
	}

	@Test
	void theNextDeadlineComesFromTheEarliestLiveOffer() {
		assertThat(deadlines.untilNext()).isEmpty();
		CurrentUser rider = riderAt(200);
		insertOffer(insertOrder(outlet, nancy, "READY", null), rider, "OFFERED", 20);
		insertOffer(insertOrder(outlet, nancy, "READY", null), rider, "OFFERED", 10);
		insertOffer(insertOrder(outlet, nancy, "READY", null), rider, "EXPIRED", 1);
		assertThat(deadlines.untilNext().orElseThrow().toMillis()).isBetween(9000L, 10000L);
	}

	private UUID makeReady() throws Exception {
		UUID order = insertOrder(outlet, nancy, "ACCEPTED", null);
		moveOrder(staff, order, "READY").andExpect(status().isOk());
		return order;
	}

	private CurrentUser riderAt(int metresNorth) {
		CurrentUser rider = insertRider(outlet, 2);
		placeRider(rider, metresNorth);
		return rider;
	}

	/** Holds the rider's row, as another worker does while it makes an offer. */
	private void whileLocked(CurrentUser rider, Runnable action) {
		transactions.executeWithoutResult(status -> {
			jdbc.sql("SELECT id FROM riders WHERE id = ? FOR NO KEY UPDATE").param(rider.id()).query(UUID.class).single();
			action.run();
		});
	}

	private void skipTheWait() {
		jdbc.sql("UPDATE dispatch_jobs SET run_at = now() WHERE status = 'PENDING'").update();
	}

	private long pendingJobs() {
		return jdbc.sql("SELECT count(*) FROM dispatch_jobs WHERE status = 'PENDING'").query(Long.class).single();
	}

	private List<UUID> offeredTo(UUID order) {
		return jdbc.sql("SELECT rider_id FROM offers WHERE order_id = ? ORDER BY created_at").param(order)
				.query(UUID.class).list();
	}

}
