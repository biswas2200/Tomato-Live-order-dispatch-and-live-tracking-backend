package com.tomatolive.backend.orders;

import java.math.BigDecimal;
import java.util.UUID;

/** Tells orders what happened to their payment. */
public interface OrderPayments {

	/**
	 * Marks the order paid, so the outlet can accept it. An order that was already
	 * cancelled stays cancelled and gets a refund instead. Refuses an amount that
	 * differs from the order's total.
	 */
	void markPaid(UUID orderId, BigDecimal amount);

	/** Cancels an order whose payment failed. Does nothing if the order is already paid. */
	void markFailed(UUID orderId);

}
