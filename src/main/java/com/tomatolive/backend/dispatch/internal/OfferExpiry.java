package com.tomatolive.backend.dispatch.internal;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Closes offers that ran out of time and sends their orders back to the queue. */
@Component
@RequiredArgsConstructor
class OfferExpiry implements DeadlineSource {

	private final OfferRepository offers;
	private final DispatchQueue queue;

	/** Returns how many offers were closed. */
	@Transactional
	public int expireDue() {
		List<UUID> ordersWithoutRider = offers.expireDue();
		ordersWithoutRider.forEach(queue::add);
		return ordersWithoutRider.size();
	}

	@Override
	public Optional<Duration> untilNext() {
		return offers.secondsUntilNextDeadline().map(seconds -> Duration.ofNanos((long) (seconds * 1e9)));
	}

}
