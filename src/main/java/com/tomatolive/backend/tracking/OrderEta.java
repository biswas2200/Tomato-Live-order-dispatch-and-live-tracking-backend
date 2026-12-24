package com.tomatolive.backend.tracking;

import com.tomatolive.backend.orders.OrderView;
import java.time.Duration;
import java.util.Optional;

/** Estimates when an order arrives. */
public interface OrderEta {

	/** The time left, or nothing while no rider has the order or the rider's position is unknown. */
	Optional<Duration> of(OrderView order);

}
