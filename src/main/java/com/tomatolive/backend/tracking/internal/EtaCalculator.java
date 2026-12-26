package com.tomatolive.backend.tracking.internal;

import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.shared.GeoPoint;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Straight-line distance times a road factor, divided by the rider's own speed. */
@Component
@RequiredArgsConstructor
class EtaCalculator {

	private final TrackingProperties properties;

	/**
	 * Before pickup the rider still has to pass by the outlet.
	 *
	 * @param speedMps   null when not known yet
	 * @param dropoff    null when the customer gave none; then only the way to the outlet can be estimated
	 * @param stopBefore another customer served first on the same trip, or null
	 */
	Optional<Duration> estimate(OrderStatus status, GeoPoint rider, Double speedMps, GeoPoint outlet, GeoPoint dropoff,
			OrderView stopBefore) {
		if (status != OrderStatus.READY && (status != OrderStatus.PICKED_UP || dropoff == null)) {
			return Optional.empty();
		}
		double metres = 0;
		GeoPoint place = rider;
		if (status == OrderStatus.READY || stopBefore != null && stopBefore.status() == OrderStatus.READY) {
			metres += place.metresTo(outlet);
			place = outlet;
		}
		if (dropoff != null) {
			if (stopBefore != null) {
				metres += place.metresTo(stopBefore.dropoff());
				place = stopBefore.dropoff();
			}
			metres += place.metresTo(dropoff);
		}
		double speed = speedMps == null ? properties.defaultSpeedMps() : Math.max(speedMps, properties.minimumSpeedMps());
		return Optional.of(Duration.ofSeconds(Math.round(metres * properties.roadFactor() / speed)));
	}

}
