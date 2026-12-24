package com.tomatolive.backend.orders;

/** Where an order is on its way from the outlet to the customer. */
public enum OrderStatus {
	PLACED, ACCEPTED, READY, PICKED_UP, DELIVERED, CANCELLED;

	/** True when nothing more can happen to the order. */
	public boolean isFinal() {
		return this == DELIVERED || this == CANCELLED;
	}
}
