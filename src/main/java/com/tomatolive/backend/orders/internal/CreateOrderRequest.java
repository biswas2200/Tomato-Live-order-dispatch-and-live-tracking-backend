package com.tomatolive.backend.orders.internal;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.GeoPoint;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Body of an order. The brief does not fix the field names, so common
 * alternatives are accepted. Either every item has a price, or a total is sent.
 */
record CreateOrderRequest(
		@NotNull @JsonAlias({ "outlet_id", "restaurantId", "outletId" }) UUID restaurantId,
		@Valid @Size(max = 100) List<@NotNull @Valid Item> items,
		@DecimalMin("0.01") @Digits(integer = 8, fraction = 2) @JsonAlias({ "total_amount", "amount" }) BigDecimal total,
		@Valid @JsonAlias({ "delivery_location", "dropoff_location" }) GeoPoint dropoff) {

	private static final BigDecimal LARGEST_TOTAL = new BigDecimal("99999999.99");

	record Item(
			@NotBlank @Size(max = 200) String name,
			@DecimalMin("0") @Digits(integer = 8, fraction = 2) @JsonAlias("unit_price") BigDecimal price,
			@NotNull @Min(1) @Max(1000) @JsonAlias("qty") Integer quantity) {
	}

	/** Adds up the items when all have prices. Only then is the customer's own total ignored. */
	BigDecimal payable() {
		boolean allPriced = items != null && !items.isEmpty() && items.stream().allMatch(item -> item.price() != null);
		BigDecimal payable = allPriced
				? items.stream().map(item -> item.price().multiply(BigDecimal.valueOf(item.quantity())))
						.reduce(BigDecimal.ZERO, BigDecimal::add)
				: total;
		if (payable == null) {
			throw ApiException.invalid("total", "send a total, or a price for every item");
		}
		if (payable.signum() <= 0 || payable.compareTo(LARGEST_TOTAL) > 0) {
			throw ApiException.invalid("total", "must be more than 0 and at most " + LARGEST_TOTAL);
		}
		return payable;
	}

	List<OrderLine> lines() {
		return items == null ? List.of()
				: items.stream().map(item -> new OrderLine(item.name(), item.price(), item.quantity())).toList();
	}

}
