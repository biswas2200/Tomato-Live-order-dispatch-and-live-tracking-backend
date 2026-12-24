package com.tomatolive.backend.delays.internal;

import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.dispatch.OfferHistory;
import com.tomatolive.backend.orders.OrderView;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Several riders in a row did not take the order. */
@Component
@Order(1)
@RequiredArgsConstructor
class NoRiderRule implements DelayRule {

	private final OfferHistory offers;
	private final DelayProperties properties;

	@Override
	public DelayLabel label() {
		return DelayLabel.NO_RIDER_AVAILABLE;
	}

	@Override
	public boolean matches(OrderView order) {
		return offers.countMissed(order.id()) >= properties.missedOffers();
	}

}
