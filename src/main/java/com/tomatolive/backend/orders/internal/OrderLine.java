package com.tomatolive.backend.orders.internal;

import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** One stored line of an order. */
@Embeddable
record OrderLine(String name, BigDecimal price, int quantity) {

	/** Compares prices by value, because 50 and 50.00 are the same price. */
	boolean isSameAs(OrderLine other) {
		boolean samePrice = price == null || other.price == null ? price == other.price
				: price.compareTo(other.price) == 0;
		return samePrice && name.equals(other.name) && quantity == other.quantity;
	}
}
