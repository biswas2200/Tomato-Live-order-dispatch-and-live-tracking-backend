package com.tomatolive.backend.orders.internal;

import com.tomatolive.backend.orders.OrderEvents.OrderStatusChanged;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.SharedTrips;
import com.tomatolive.backend.orders.internal.TripRepository.WaitingPickup;
import com.tomatolive.backend.shared.GeoPoint;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Finds, locks and saves shared trips. */
@Component
@RequiredArgsConstructor
@Transactional
class TripStore implements SharedTrips {

	private final TripRepository trips;
	private final ApplicationEventPublisher events;

	@Override
	@Transactional(readOnly = true)
	public List<Pickup> pickupsAt(UUID outletId) {
		return trips.findPickups(outletId).stream().map(TripStore::toPickup).toList();
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<Pickup> lockOnlyOther(UUID riderId, UUID orderId, UUID outletId) {
		// Two statements: only the second sees what others saved while the first waited for the lock.
		return trips.lockPickupsOf(riderId, orderId).isEmpty() ? Optional.empty()
				: trips.findOnlyOther(riderId, orderId, outletId).map(TripStore::toPickup);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void save(UUID firstStop, UUID secondStop) {
		trips.save(UUID.randomUUID(), firstStop, secondStop);
		// Whoever watches one of the orders gets the new arrival time.
		events.publishEvent(new OrderStatusChanged(firstStop));
		events.publishEvent(new OrderStatusChanged(secondStop));
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<OrderView> openStopBefore(OrderView order) {
		return order.trip() == null || order.trip().stop() == 1 ? Optional.empty()
				: trips.findOpenFirstStop(order.trip().id()).map(CustomerOrder::toView);
	}

	private static Pickup toPickup(WaitingPickup found) {
		return new Pickup(found.getOrderId(), found.getRiderId(), new GeoPoint(found.getLat(), found.getLng()));
	}

}
