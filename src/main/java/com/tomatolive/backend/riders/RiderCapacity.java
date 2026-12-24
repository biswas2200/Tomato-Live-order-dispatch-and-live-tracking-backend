package com.tomatolive.backend.riders;

import java.util.List;
import java.util.UUID;

/** Counts how many orders each rider carries. The count never passes the rider's capacity. */
public interface RiderCapacity {

	/** Takes one place if the rider has room. Returns false when the rider is full. */
	boolean claim(UUID riderId);

	/** A rider whose count nobody else can change until the current transaction ends. */
	record LockedRider(UUID id, int freePlaces) {
	}

	/**
	 * Locks the first rider of the list who has room and is not locked by another
	 * worker, so that workers do not queue for the same rider. When there is none,
	 * waits for the first of the list. That rider may turn out to have no free place.
	 */
	LockedRider lockFirst(List<UUID> riderIds);

	/** Gives one place back. */
	void release(UUID riderId);

}
