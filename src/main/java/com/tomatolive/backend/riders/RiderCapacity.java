package com.tomatolive.backend.riders;

import java.util.UUID;

/** Counts how many orders each rider carries. The count never passes the rider's capacity. */
public interface RiderCapacity {

	/** Takes one place if the rider has room. Returns false when the rider is full. */
	boolean claim(UUID riderId);

	/**
	 * Returns how many more orders the rider can carry, and locks the count until
	 * the current transaction ends. Two workers can then not both use the last place.
	 */
	int lockFreePlaces(UUID riderId);

	/** Gives one place back. */
	void release(UUID riderId);

}
