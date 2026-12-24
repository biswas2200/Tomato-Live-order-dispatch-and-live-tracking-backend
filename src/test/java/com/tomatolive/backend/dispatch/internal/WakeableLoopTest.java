package com.tomatolive.backend.dispatch.internal;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** When a background loop runs its step, and when it sleeps. */
class WakeableLoopTest {

	private final List<Long> runs = new CopyOnWriteArrayList<>();
	private WakeableLoop loop;

	@AfterEach
	void stop() {
		loop.stop();
	}

	@Test
	void sleepsExactlyAsLongAsTheStepAsks() {
		start(() -> Duration.ofMillis(300), Duration.ofSeconds(60));
		await().atMost(5, SECONDS).until(() -> runs.size() >= 2);
		assertThat(gap()).isBetween(295L, 600L);
	}

	@Test
	void wakesEarlyWhenToldTo() {
		start(() -> Duration.ofSeconds(30), Duration.ofSeconds(60));
		await().until(() -> runs.size() == 1);
		loop.wake();
		await().atMost(1, SECONDS).until(() -> runs.size() == 2);
	}

	@Test
	void aWakeDuringTheStepIsNotLost() {
		AtomicInteger calls = new AtomicInteger();
		start(() -> {
			if (calls.incrementAndGet() == 1) {
				loop.wake();
			}
			return Duration.ofSeconds(30);
		}, Duration.ofSeconds(60));
		await().atMost(1, SECONDS).until(() -> runs.size() == 2);
	}

	@Test
	void neverSleepsLongerThanTheCap() {
		start(() -> Duration.ofHours(1), Duration.ofMillis(200));
		await().atMost(2, SECONDS).until(() -> runs.size() >= 3);
	}

	@Test
	void anErrorDoesNotStopTheLoop() {
		AtomicInteger calls = new AtomicInteger();
		start(() -> {
			if (calls.incrementAndGet() == 1) {
				throw new IllegalStateException("database is down");
			}
			return Duration.ofSeconds(30);
		}, Duration.ofSeconds(60));
		await().atMost(3, SECONDS).until(() -> runs.size() == 2);
		assertThat(gap()).as("waits before the next try").isGreaterThanOrEqualTo(45);
	}

	@Test
	void stopsAndStartsAgain() {
		start(() -> Duration.ofMillis(10), Duration.ofSeconds(60));
		await().until(() -> runs.size() > 2);
		loop.stop();
		int stoppedAt = runs.size();
		assertThat(loop.isRunning()).isFalse();
		loop.start();
		await().atMost(1, SECONDS).until(() -> runs.size() > stoppedAt);
	}

	private void start(Supplier<Duration> step, Duration cap) {
		loop = new WakeableLoop("test", () -> {
			runs.add(System.nanoTime());
			return step.get();
		}, cap, Duration.ofMillis(50));
		loop.start();
	}

	private long gap() {
		return Duration.ofNanos(runs.get(1) - runs.get(0)).toMillis();
	}

}
