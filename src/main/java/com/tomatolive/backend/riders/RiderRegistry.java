package com.tomatolive.backend.riders;

import java.util.List;
import java.util.UUID;

/** Adds rider profiles for user accounts. */
public interface RiderRegistry {

	/** Creates a rider who waits for approval by their outlet. */
	void registerPending(UUID userId, UUID fleetId, UUID outletId);

	/** Creates test riders who may work at once for every outlet of the fleet. */
	void registerApproved(List<UUID> userIds, UUID fleetId, int capacity);

}
