package com.tomatolive.backend.delays;

import com.tomatolive.backend.orders.OrderView;
import java.util.Optional;

/** Explains delays from what really happened to an order. */
public interface DelayReasons {

	/** The reason as of now, or nothing when no rule finds a delay. */
	Optional<DelayLabel> of(OrderView order);

}
