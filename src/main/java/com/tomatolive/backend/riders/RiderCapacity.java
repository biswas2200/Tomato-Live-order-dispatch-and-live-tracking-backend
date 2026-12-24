package com.tomatolive.backend.riders;

import java.util.UUID;

/** Counts how many orders each rider carries. The count never passes the rider's capacity. */
public interface RiderCapacity {

	/** Takes one place if the rider has room. Returns false when the rider is full. */
	boolean claim(UUID riderId);

	/** Gives one place back. */
	void release(UUID riderId);

}
