package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.shared.GeoPoint;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Chooses which rider to ask first. Today that is simply the nearest one who can take the order. */
@Component
@RequiredArgsConstructor
class CandidateFinder {

	private final CandidateRepository candidates;
	private final DispatchProperties properties;

	/** @param excluded riders the caller already found to be full */
	Optional<UUID> findNearest(UUID orderId, UUID fleetId, GeoPoint outlet, int radiusMetres, Set<UUID> excluded) {
		return candidates.findNearest(orderId, fleetId, outlet.lat(), outlet.lng(), radiusMetres,
				properties.riderOfflineAfter().toSeconds(), excluded.toArray(UUID[]::new));
	}

}
