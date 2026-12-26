package com.tomatolive.backend.orders;

import com.tomatolive.backend.shared.GeoPoint;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/** Orders that are ready and need a rider. */
public interface UnassignedOrders {

	/**
	 * Locks the order until the current transaction ends, so it cannot be cancelled
	 * or assigned meanwhile. Returns nothing when it no longer needs a rider.
	 */
	Optional<UnassignedOrder> lock(UUID orderId);

	/**
	 * @param waiting how long ago the order became READY
	 * @param dropoff null when the customer gave no address
	 */
	record UnassignedOrder(UUID id, UUID outletId, Duration waiting, GeoPoint dropoff) {
	}

}
