package com.tomatolive.backend.orders;

import com.tomatolive.backend.shared.GeoPoint;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Two orders of one outlet that one rider delivers on one trip. */
public interface SharedTrips {

	/** Orders at this outlet that a rider will collect, where the rider has no other open order. */
	List<Pickup> pickupsAt(UUID outletId);

	/**
	 * The one other order this rider has, if it still waits at the outlet. Locks it
	 * until the current transaction ends, so it cannot be picked up or cancelled
	 * meanwhile. Call this before locking the rider: a cancellation also locks the
	 * order first and the rider second, and a different sequence could block both.
	 */
	Optional<Pickup> lockOnlyOther(UUID riderId, UUID orderId, UUID outletId);

	/** Puts both orders on one trip, in this sequence. */
	void save(UUID firstStop, UUID secondStop);

	/** The order delivered before this one on the same trip, while it is still open. */
	Optional<OrderView> openStopBefore(OrderView order);

	/** An order on its way to being collected, and where it goes. */
	record Pickup(UUID orderId, UUID riderId, GeoPoint dropoff) {
	}

}
