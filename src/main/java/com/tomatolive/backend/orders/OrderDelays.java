package com.tomatolive.backend.orders;

import java.util.UUID;

/** Keeps the reason for a delay with the order. */
public interface OrderDelays {

	/** Saves the label. Must run inside the transaction that changes the order. */
	void label(UUID orderId, String label);

}
