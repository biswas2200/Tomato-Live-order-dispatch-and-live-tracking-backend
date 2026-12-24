package com.tomatolive.backend.location.internal;

import com.tomatolive.backend.location.Ping;
import com.tomatolive.backend.location.RiderPosition;
import java.util.List;

/** Saves a batch of pings and returns the positions that changed. */
@FunctionalInterface
interface PositionWriter {

	/** At most one ping per rider, ordered by rider id. */
	List<RiderPosition> write(List<Ping> pings);

}
