package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.shared.GeoPoint;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Decides in which order riders are asked. Today that is simply nearest first. */
@Component
@RequiredArgsConstructor
class CandidateFinder {

	private final CandidateRepository candidates;
	private final DispatchProperties properties;

	/** Returns the riders to ask, best first. Empty when nobody inside the radius can take the order. */
	List<UUID> findNearest(UUID orderId, UUID fleetId, GeoPoint outlet, int radiusMetres) {
		return candidates.findNearest(orderId, fleetId, outlet.lat(), outlet.lng(), radiusMetres,
				properties.riderOfflineAfter().toSeconds());
	}

}
