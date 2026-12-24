package com.tomatolive.backend.orders;

import java.util.UUID;

/** Gives a ready order to a rider. */
public interface OrderAssignment {

	/** Assigns the rider if the order is READY and has none. Returns false otherwise. */
	boolean assign(UUID orderId, UUID riderId);

}
