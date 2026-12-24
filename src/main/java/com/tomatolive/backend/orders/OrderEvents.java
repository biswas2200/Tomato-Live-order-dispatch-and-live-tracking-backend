package com.tomatolive.backend.orders;

import java.util.UUID;

/**
 * What happened to an order. Published inside the transaction that made the
 * change, so a listener's own changes are saved or undone together with it.
 */
public final class OrderEvents {

	private OrderEvents() {
	}

	/** The food is ready and needs a rider. */
	public record OrderReady(UUID orderId) {
	}

	/** The rider has the food. */
	public record OrderPickedUp(UUID orderId) {
	}

	/** The order was delivered or cancelled. The rider is null when none was assigned. */
	public record OrderClosed(UUID orderId, UUID riderId) {
	}

	/** The status changed, or a rider was assigned. */
	public record OrderStatusChanged(UUID orderId) {
	}

}
