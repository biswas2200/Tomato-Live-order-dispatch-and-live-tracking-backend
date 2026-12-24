package com.tomatolive.backend.orders;

import com.tomatolive.backend.shared.GeoPoint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An order as the API and the other modules see it. */
public record OrderView(UUID id, OrderStatus status, PaymentStatus paymentStatus, BigDecimal total, UUID restaurantId,
		UUID customerId, UUID riderId, List<Item> items, GeoPoint dropoff, String delayLabel, String cancelReason,
		Instant createdAt, Instant acceptedAt, Instant readyAt, Instant pickedUpAt, Instant deliveredAt,
		Instant cancelledAt) {

	/** One line of the order. The price is null when the customer sent only a total. */
	public record Item(String name, BigDecimal price, int quantity) {
	}

}
