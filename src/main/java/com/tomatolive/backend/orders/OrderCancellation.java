package com.tomatolive.backend.orders;

import java.util.UUID;

/** Cancels orders that no rider can take. */
public interface OrderCancellation {

	/** Cancels the order if it is still READY without a rider. Returns false otherwise. */
	boolean cancelUnfulfilled(UUID orderId, String reason);

}
