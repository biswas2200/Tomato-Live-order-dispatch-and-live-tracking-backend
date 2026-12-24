package com.tomatolive.backend.shared;

import static org.assertj.core.api.Assertions.assertThat;

import com.tomatolive.backend.shared.RateLimitProperties.Limit;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** Allows a burst, then one more call each time the interval passes. */
class RateLimiterTest {

	private final AtomicLong now = new AtomicLong();
	private final RateLimiter limiter = new RateLimiter(new Limit(3, Duration.ofSeconds(10)), now::get);

	@Test
	void allowsTheBurstThenSaysHowLongToWait() {
		takeAll("a");
		assertThat(limiter.take("a")).contains(Duration.ofSeconds(10));
		pass(4);
		assertThat(limiter.take("a")).contains(Duration.ofSeconds(6));
		pass(6);
		assertThat(limiter.take("a")).isEmpty();
		assertThat(limiter.take("a")).isPresent();
	}

	@Test
	void neverSavesUpMoreThanTheBurst() {
		takeAll("a");
		pass(1000);
		takeAll("a");
		assertThat(limiter.take("a")).isPresent();
	}

	@Test
	void countsEachKeyAlone() {
		takeAll("a");
		assertThat(limiter.take("b")).isEmpty();
	}

	@Test
	void forgettingAKeyStartsItAgain() {
		takeAll("a");
		limiter.forget("a");
		takeAll("a");
	}

	@Test
	void dropsKeysThatAreFullAgain() {
		takeAll("a");
		pass(25);
		limiter.take("b");
		limiter.dropIdle();
		assertThat(limiter.size()).isEqualTo(2);
		pass(10);
		limiter.dropIdle();
		assertThat(limiter.size()).isZero();
	}

	@Test
	void parallelCallsCannotExceedTheBurst() {
		AtomicInteger allowed = new AtomicInteger();
		try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
			for (int i = 0; i < 200; i++) {
				threads.execute(() -> limiter.take("a").ifPresentOrElse(wait -> { }, allowed::incrementAndGet));
			}
		}
		assertThat(allowed).hasValue(3);
	}

	private void takeAll(String key) {
		for (int i = 0; i < 3; i++) {
			assertThat(limiter.take(key)).isEmpty();
		}
	}

	private void pass(int seconds) {
		now.addAndGet(Duration.ofSeconds(seconds).toNanos());
	}

}
