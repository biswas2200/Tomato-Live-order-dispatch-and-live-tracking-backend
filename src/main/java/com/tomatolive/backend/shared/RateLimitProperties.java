package com.tomatolive.backend.shared;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How many calls are allowed.
 *
 * @param person        calls of one signed-in person
 * @param address       calls without a token from one network address
 * @param login         wrong passwords for one email
 * @param addressHeader the header in which a trusted proxy puts the caller's address. Blank means
 *                      that callers connect directly. Set it only behind a proxy that overwrites it.
 */
@ConfigurationProperties("rate-limit")
public record RateLimitProperties(Limit person, Limit address, Limit login, String addressHeader) {

	/** At most "burst" calls at once, and one more each time "every" has passed. */
	public record Limit(int burst, Duration every) {

		public Limit {
			if (burst < 1 || !every.isPositive()) {
				throw new IllegalArgumentException("A rate limit needs a burst of at least 1 and a positive interval.");
			}
		}

	}

}
