package com.tomatolive.backend.orders.internal;

import static com.tomatolive.backend.orders.OrderStatus.ACCEPTED;
import static com.tomatolive.backend.orders.OrderStatus.CANCELLED;
import static com.tomatolive.backend.orders.OrderStatus.DELIVERED;
import static com.tomatolive.backend.orders.OrderStatus.PICKED_UP;
import static com.tomatolive.backend.orders.OrderStatus.PLACED;
import static com.tomatolive.backend.orders.OrderStatus.READY;

import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.shared.Role;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** The state machine as two tables: which moves exist, and which role may ask for each target. */
final class OrderMoves {

	private static final Map<OrderStatus, Set<OrderStatus>> LEGAL = Map.of(
			PLACED, EnumSet.of(ACCEPTED, CANCELLED),
			ACCEPTED, EnumSet.of(READY, CANCELLED),
			READY, EnumSet.of(PICKED_UP, CANCELLED),
			PICKED_UP, EnumSet.of(DELIVERED, CANCELLED),
			DELIVERED, EnumSet.noneOf(OrderStatus.class),
			CANCELLED, EnumSet.noneOf(OrderStatus.class));

	private static final Map<Role, Set<OrderStatus>> TARGETS = Map.of(
			Role.CUSTOMER, EnumSet.of(CANCELLED),
			Role.OUTLET_STAFF, EnumSet.of(ACCEPTED, READY, CANCELLED),
			Role.RIDER, EnumSet.of(PICKED_UP, DELIVERED),
			Role.ADMIN, EnumSet.allOf(OrderStatus.class));

	private OrderMoves() {
	}

	static boolean isLegal(OrderStatus from, OrderStatus to) {
		return LEGAL.get(from).contains(to);
	}

	static boolean mayAskFor(Role role, OrderStatus target) {
		return TARGETS.get(role).contains(target);
	}

	/** From READY on, food is cooked or on the road, and only operations may cancel. */
	static boolean isPastFreeCancellation(OrderStatus status) {
		return status == READY || status == PICKED_UP;
	}

}
