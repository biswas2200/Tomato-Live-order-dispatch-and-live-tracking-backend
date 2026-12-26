package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.shared.GeoPoint;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Decides in which order riders are asked: those already going the same way, then the nearest. */
@Component
@RequiredArgsConstructor
class CandidateFinder {

	private final CandidateRepository candidates;
	private final DispatchProperties properties;

	/**
	 * Returns the riders to ask, best first.
	 *
	 * @param goingTheSameWay riders to prefer, if they may take the order at all
	 */
	List<UUID> find(UUID orderId, UUID fleetId, GeoPoint outlet, int radiusMetres, List<UUID> goingTheSameWay) {
		List<UUID> nearest = findNearest(orderId, fleetId, outlet, radiusMetres);
		if (goingTheSameWay.isEmpty()) {
			return nearest;
		}
		List<UUID> eligible = candidates.findEligible(orderId, fleetId, outlet.lat(), outlet.lng(), radiusMetres,
				properties.riderOfflineAfter().toSeconds(), goingTheSameWay.toArray(UUID[]::new));
		return Stream.concat(goingTheSameWay.stream().filter(eligible::contains), nearest.stream()).distinct().toList();
	}

	/** Returns the riders to ask, best first. Empty when nobody inside the radius can take the order. */
	List<UUID> findNearest(UUID orderId, UUID fleetId, GeoPoint outlet, int radiusMetres) {
		return candidates.findNearest(orderId, fleetId, outlet.lat(), outlet.lng(), radiusMetres,
				properties.riderOfflineAfter().toSeconds());
	}

}
