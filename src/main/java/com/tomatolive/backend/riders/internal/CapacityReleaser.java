package com.tomatolive.backend.riders.internal;

import com.tomatolive.backend.orders.OrderEvents.OrderClosed;
import com.tomatolive.backend.riders.RiderCapacity;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Frees the rider's place when their order ends, in the same transaction as the ending. */
@Component
@RequiredArgsConstructor
class CapacityReleaser {

	private final RiderCapacity capacity;

	@EventListener
	void on(OrderClosed event) {
		if (event.riderId() != null) {
			capacity.release(event.riderId());
		}
	}

}
