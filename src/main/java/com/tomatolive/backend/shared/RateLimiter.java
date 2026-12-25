package com.tomatolive.backend.shared;

import com.tomatolive.backend.shared.RateLimitProperties.Limit;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.LongSupplier;

/**
 * Counts calls per key. For each key it stores one number: the time at which the
 * whole burst is available again. Every call moves that time forward by one
 * interval, and a call that would move it too far ahead is refused.
 */
public class RateLimiter {

	private final long interval;
	private final long furthestAhead;
	private final LongSupplier nanoClock;
	private final ConcurrentMap<String, Long> fullAgainAt = new ConcurrentHashMap<>();

	public RateLimiter(Limit limit, LongSupplier nanoClock) {
		this.interval = limit.every().toNanos();
		this.furthestAhead = Math.multiplyExact(interval, limit.burst());
		this.nanoClock = nanoClock;
	}

	/** Counts one call. Returns nothing when it is allowed, or else how long to wait. */
	public Optional<Duration> take(String key) {
		long now = nanoClock.getAsLong();
		long[] wait = new long[1];
		fullAgainAt.compute(key, (k, stored) -> {
			long from = stored == null || stored - now < 0 ? now : stored;
			long next = from + interval;
			wait[0] = next - now - furthestAhead;
			return wait[0] > 0 ? stored : Long.valueOf(next);
		});
		return wait[0] > 0 ? Optional.of(Duration.ofNanos(wait[0])) : Optional.empty();
	}

	/** Gives the key its whole burst back. */
	void forget(String key) {
		fullAgainAt.remove(key);
	}

	/** Frees the memory of keys that have their whole burst again. */
	public void dropIdle() {
		long now = nanoClock.getAsLong();
		fullAgainAt.values().removeIf(time -> time - now <= 0);
	}

	int size() {
		return fullAgainAt.size();
	}

}
