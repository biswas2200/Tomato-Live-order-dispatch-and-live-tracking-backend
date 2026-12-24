package com.tomatolive.backend.orders.internal;

import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** One stored line of an order. */
@Embeddable
record OrderLine(String name, BigDecimal price, int quantity) {
}
