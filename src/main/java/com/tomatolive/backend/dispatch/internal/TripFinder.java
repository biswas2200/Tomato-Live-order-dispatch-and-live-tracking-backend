package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.dispatch.internal.TripPlanner.Trip;
import com.tomatolive.backend.orders.OrderLookup;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.SharedTrips;
import com.tomatolive.backend.orders.UnassignedOrders.UnassignedOrder;
import com.tomatolive.backend.outlets.OutletDirectory;
import com.tomatolive.backend.shared.GeoPoint;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Finds riders who can take an order along on a trip they already have, and saves the shared trip. */
@Component
class TripFinder {

	private final SharedTrips trips;
	private final OrderLookup orders;
	private final OutletDirectory outlets;
	private final TripPlanner planner;
	private final boolean enabled;

	/** A rider, and how much longer the trip gets. */
	private record Match(UUID riderId, double extraMetres) {
	}

	TripFinder(SharedTrips trips, OrderLookup orders, OutletDirectory outlets, DispatchProperties properties) {
		this.trips = trips;
		this.orders = orders;
		this.outlets = outlets;
		this.planner = new TripPlanner(properties.batching().maxExtraMetres());
		this.enabled = properties.batching().enabled();
	}

	/** Riders on their way to this outlet for a customer in the same direction, shortest extra way first. */
	List<UUID> ridersGoingTheSameWay(UnassignedOrder order, GeoPoint outlet) {
		if (!enabled || order.dropoff() == null) {
			return List.of();
		}
		return trips.pickupsAt(order.outletId()).stream()
				.flatMap(pickup -> planner.plan(outlet, pickup.dropoff(), order.dropoff())
						.map(trip -> new Match(pickup.riderId(), trip.extraMetres())).stream())
				.sorted(Comparator.comparingDouble(Match::extraMetres)).map(Match::riderId).toList();
	}

	/** Joins the order with the rider's other order, if that one is still at the outlet and in the same direction. */
	void joinTrip(UUID orderId, UUID riderId) {
		if (!enabled) {
			return;
		}
		OrderView order = orders.find(orderId).orElseThrow();
		GeoPoint outlet = outlets.get(order.restaurantId()).location();
		trips.lockOnlyOther(riderId, orderId, order.restaurantId())
				.ifPresent(other -> planner.plan(outlet, other.dropoff(), order.dropoff())
						.ifPresent(trip -> save(trip, other.orderId(), orderId)));
	}

	private void save(Trip trip, UUID first, UUID second) {
		if (trip.firstGoesFirst()) {
			trips.save(first, second);
		}
		else {
			trips.save(second, first);
		}
	}

}
