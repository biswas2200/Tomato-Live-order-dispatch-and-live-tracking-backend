package com.tomatolive.backend.shared;

import java.time.Duration;
import java.util.Optional;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The limits of this application. They are counted in memory, so each instance counts alone. */
@Component
public class RateLimits {

	private final RateLimiter people;
	private final RateLimiter addresses;
	private final RateLimiter logins;

	RateLimits(RateLimitProperties properties) {
		this.people = new RateLimiter(properties.person(), System::nanoTime);
		this.addresses = new RateLimiter(properties.address(), System::nanoTime);
		this.logins = new RateLimiter(properties.login(), System::nanoTime);
	}

	/** Counts one call of a signed-in person, and refuses it when there were too many. */
	void countPerson(String id) {
		refuse(people.take(id), "RATE_LIMITED", "Too many requests. Please slow down.");
	}

	/** Counts one call without a token, and refuses it when there were too many. */
	void countAddress(String address) {
		refuse(addresses.take(address), "RATE_LIMITED", "Too many requests. Please slow down.");
	}

	/**
	 * Counts one login attempt before its password is checked, so parallel guesses
	 * are counted too. The account is counted, not the address, because a guesser
	 * can change addresses.
	 */
	public void countLogin(String email) {
		refuse(logins.take(email), "TOO_MANY_ATTEMPTS", "Too many login attempts for this account. Try again later.");
	}

	/** A correct password clears the count. */
	public void loginSucceeded(String email) {
		logins.forget(email);
	}

	@Scheduled(fixedDelay = 60_000)
	void dropIdle() {
		people.dropIdle();
		addresses.dropIdle();
		logins.dropIdle();
	}

	private static void refuse(Optional<Duration> wait, String code, String detail) {
		if (wait.isPresent()) {
			throw ApiException.tooMany(code, detail, wait.get());
		}
	}

}
