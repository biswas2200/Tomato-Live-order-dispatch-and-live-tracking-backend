package com.tomatolive.backend.dispatch.internal;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Repeats a step on its own virtual thread. The step says how long to sleep
 * afterwards. wake() cuts the sleep short. An error never ends the loop.
 */
@Slf4j
@RequiredArgsConstructor
class WakeableLoop {

	private static final Duration LONGEST_STOP = Duration.ofSeconds(10);

	private final String name;
	private final Supplier<Duration> step;
	/** Limits the damage if a wake-up is ever lost. */
	private final Duration longestSleep;
	private final Duration pauseAfterError;

	private final Semaphore wakeUps = new Semaphore(0);
	private volatile boolean running;
	private Thread thread;

	synchronized void start() {
		if (!running) {
			running = true;
			thread = Thread.ofVirtual().name(name).start(this::repeat);
		}
	}

	/** Lets the current step finish, then ends the loop. */
	synchronized void stop() {
		if (!running) {
			return;
		}
		running = false;
		wake();
		try {
			thread.join(LONGEST_STOP);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** Makes the loop run its step soon. A wake-up during a step counts for the next sleep. */
	void wake() {
		wakeUps.release();
	}

	boolean isRunning() {
		return running;
	}

	private void repeat() {
		try {
			while (running) {
				wakeUps.drainPermits();
				try {
					sleep(step.get());
				}
				catch (RuntimeException e) {
					log.error("Loop {} failed. It tries again in {}.", name, pauseAfterError, e);
					Thread.sleep(pauseAfterError);
				}
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			running = false;
		}
	}

	private void sleep(Duration asked) throws InterruptedException {
		Duration sleep = asked.compareTo(longestSleep) < 0 ? asked : longestSleep;
		wakeUps.tryAcquire(sleep.toNanos(), TimeUnit.NANOSECONDS);
	}

}
