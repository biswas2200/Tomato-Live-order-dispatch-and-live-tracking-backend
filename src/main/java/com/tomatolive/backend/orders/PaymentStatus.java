package com.tomatolive.backend.orders;

/** What we know about the money. REFUND_PENDING means paid, but the order will not be delivered. */
public enum PaymentStatus {
	PENDING, PAID, FAILED, REFUND_PENDING
}
