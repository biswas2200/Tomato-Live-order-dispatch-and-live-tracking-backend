package com.tomatolive.backend.riders;

import java.util.UUID;

/** Adds rider profiles for user accounts. */
public interface RiderRegistry {

	/** Creates a rider who waits for approval by their outlet. */
	void registerPending(UUID userId, UUID fleetId, UUID outletId);

}
