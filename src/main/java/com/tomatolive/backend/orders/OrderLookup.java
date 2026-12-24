package com.tomatolive.backend.orders;

import com.tomatolive.backend.shared.CurrentUser;
import java.util.Optional;
import java.util.UUID;

/** Reads orders on behalf of a person. */
public interface OrderLookup {

	/**
	 * Returns the order if this person is involved in it. Otherwise refuses with
	 * ORDER_NOT_FOUND, so strangers cannot learn which orders exist. An outlet
	 * cannot see an order before it is paid.
	 */
	OrderView get(CurrentUser user, UUID orderId);

	/** Reads an order for the system itself, without checking who asks. */
	Optional<OrderView> find(UUID orderId);

	/** The newest order this customer placed, if there is one. */
	Optional<OrderView> latestOf(UUID customerId);

}
