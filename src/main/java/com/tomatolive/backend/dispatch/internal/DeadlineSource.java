package com.tomatolive.backend.dispatch.internal;

import java.time.Duration;
import java.util.Optional;

/** Knows when the next open offer runs out, by the database clock. */
interface DeadlineSource {

	/** The time left, zero or negative when an offer is already overdue, or empty when none is open. */
	Optional<Duration> untilNext();

}
