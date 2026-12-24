package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.dispatch.internal.DispatchEvents.JobQueued;
import com.tomatolive.backend.dispatch.internal.DispatchEvents.OfferOpened;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Runs dispatch in the background, never inside a request. All state is in the
 * database, so after a restart the loops simply continue.
 */
@Component
@ConditionalOnProperty(name = "background.enabled", matchIfMissing = true)
class DispatchLoops implements SmartLifecycle {

	/**
	 * Sleep when no order or offer is waiting. New ones wake the loops at once, so this
	 * only limits the damage of a lost wake-up. It is long so that the database can pause.
	 */
	static final Duration QUIET = Duration.ofMinutes(30);
	private static final Duration QUEUE_POLL = Duration.ofSeconds(1);
	private static final Duration PAUSE_AFTER_ERROR = Duration.ofSeconds(1);

	private final WakeableLoop timer;
	private final List<WakeableLoop> workers;

	DispatchLoops(DispatchWorker worker, OfferExpiry expiry, DeadlineSource deadlines, DispatchProperties properties) {
		this.timer = new WakeableLoop("offer-timer", () -> {
			expiry.expireDue();
			return deadlines.untilNext().orElse(QUIET);
		}, QUIET, PAUSE_AFTER_ERROR);
		this.workers = IntStream.rangeClosed(1, properties.workers())
				.mapToObj(number -> new WakeableLoop("dispatch-" + number,
						() -> nextSleep(worker), QUIET, PAUSE_AFTER_ERROR))
				.toList();
	}

	private static Duration nextSleep(DispatchWorker worker) {
		if (worker.runOnce()) {
			return Duration.ZERO;
		}
		return worker.hasWaitingJobs() ? QUEUE_POLL : QUIET;
	}

	@TransactionalEventListener
	void on(JobQueued event) {
		workers.forEach(WakeableLoop::wake);
	}

	@TransactionalEventListener
	void on(OfferOpened event) {
		timer.wake();
	}

	@Override
	public void start() {
		timer.start();
		workers.forEach(WakeableLoop::start);
	}

	@Override
	public void stop() {
		workers.forEach(WakeableLoop::stop);
		timer.stop();
	}

	@Override
	public boolean isRunning() {
		return timer.isRunning();
	}

}
