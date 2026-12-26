package com.tomatolive.backend.tracking.internal;

import com.tomatolive.backend.location.RiderPosition;
import com.tomatolive.backend.location.RiderPositions;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.SharedTrips;
import com.tomatolive.backend.outlets.OutletDirectory;
import com.tomatolive.backend.tracking.OrderEta;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Estimates arrival from the rider's last saved position. */
@Component
@RequiredArgsConstructor
class CurrentEta implements OrderEta {

	private final RiderPositions positions;
	private final OutletDirectory outlets;
	private final SharedTrips trips;
	private final EtaCalculator calculator;

	@Override
	public Optional<Duration> of(OrderView order) {
		if (order.riderId() == null || order.status().isFinal()) {
			return Optional.empty();
		}
		Optional<RiderPosition> rider = positions.find(order.riderId());
		return rider.flatMap(position -> calculator.estimate(order.status(), position.position(), position.speedMps(),
				outlets.get(order.restaurantId()).location(), order.dropoff(),
				trips.openStopBefore(order).orElse(null)));
	}

}
