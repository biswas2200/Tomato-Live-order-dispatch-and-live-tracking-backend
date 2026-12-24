package com.tomatolive.backend.tracking.internal;

import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.shared.GeoPoint;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Straight-line distance times a road factor, divided by the rider's own speed. */
@Component
@RequiredArgsConstructor
class EtaCalculator {

	private static final double EARTH_RADIUS_METRES = 6_371_000;

	private final TrackingProperties properties;

	/**
	 * Before pickup the rider still has to pass by the outlet.
	 *
	 * @param speedMps null when not known yet
	 * @param dropoff  null when the customer gave none; then only the way to the outlet can be estimated
	 */
	Optional<Duration> estimate(OrderStatus status, GeoPoint rider, Double speedMps, GeoPoint outlet, GeoPoint dropoff) {
		double metres;
		if (status == OrderStatus.READY) {
			metres = distance(rider, outlet) + (dropoff == null ? 0 : distance(outlet, dropoff));
		}
		else if (status == OrderStatus.PICKED_UP && dropoff != null) {
			metres = distance(rider, dropoff);
		}
		else {
			return Optional.empty();
		}
		double speed = speedMps == null ? properties.defaultSpeedMps() : Math.max(speedMps, properties.minimumSpeedMps());
		return Optional.of(Duration.ofSeconds(Math.round(metres * properties.roadFactor() / speed)));
	}

	/** The haversine formula. */
	private static double distance(GeoPoint a, GeoPoint b) {
		double halfLat = Math.toRadians(b.lat() - a.lat()) / 2;
		double halfLng = Math.toRadians(b.lng() - a.lng()) / 2;
		double h = Math.pow(Math.sin(halfLat), 2) + Math.cos(Math.toRadians(a.lat())) * Math.cos(Math.toRadians(b.lat()))
				* Math.pow(Math.sin(halfLng), 2);
		return 2 * EARTH_RADIUS_METRES * Math.asin(Math.min(1, Math.sqrt(h)));
	}

}
