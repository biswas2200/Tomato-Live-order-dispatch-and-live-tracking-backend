package com.tomatolive.backend.orders;

import java.util.UUID;

/** Completes orders whose handover was proven. */
public interface OrderDelivery {

	/** Moves the order to DELIVERED, or refuses when this rider is not carrying it. */
	void confirm(UUID orderId, UUID riderId);

}
