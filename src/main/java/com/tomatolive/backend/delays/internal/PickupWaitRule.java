package com.tomatolive.backend.delays.internal;

import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.orders.OrderView;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** The food was ready, but waited too long at the outlet. */
@Component
@Order(2)
@RequiredArgsConstructor
class PickupWaitRule implements DelayRule {

	private final DelayProperties properties;
	private final Clock clock;

	@Override
	public DelayLabel label() {
		return DelayLabel.PICKUP_DELAY;
	}

	@Override
	public boolean matches(OrderView order) {
		if (order.readyAt() == null) {
			return false;
		}
		Instant end = Stream.of(order.pickedUpAt(), order.cancelledAt()).filter(Objects::nonNull).findFirst()
				.orElseGet(clock::instant);
		return Duration.between(order.readyAt(), end).compareTo(properties.pickupLimit()) > 0;
	}

}
