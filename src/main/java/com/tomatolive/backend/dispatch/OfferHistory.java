package com.tomatolive.backend.dispatch;

import java.util.UUID;

/** Looks back at the offers of an order. */
public interface OfferHistory {

	/** How many riders let the offer run out or declined it. */
	int countMissed(UUID orderId);

}
