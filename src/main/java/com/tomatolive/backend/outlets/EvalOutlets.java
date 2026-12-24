package com.tomatolive.backend.outlets;

import com.tomatolive.backend.shared.GeoPoint;
import java.util.List;
import java.util.UUID;

/** Outlets and fleets for automated tests. */
public interface EvalOutlets {

	/** Creates a fleet for one group of test outlets and riders. */
	UUID newFleet();

	/** Returns the newest test fleet, or creates one when none exists. */
	UUID newestFleet();

	/** Creates outlets at the given place and returns their ids. */
	List<UUID> create(UUID fleetId, GeoPoint location, int count);

}
