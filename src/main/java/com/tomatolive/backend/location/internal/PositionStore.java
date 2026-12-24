package com.tomatolive.backend.location.internal;

import com.tomatolive.backend.location.Ping;
import com.tomatolive.backend.location.RiderPosition;
import com.tomatolive.backend.location.RiderPositions;
import com.tomatolive.backend.shared.GeoPoint;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Rider positions in PostGIS. */
@Component
@RequiredArgsConstructor
class PositionStore implements PositionWriter, RiderPositions {

	private final RiderLocationRepository locations;

	@Override
	public List<RiderPosition> write(List<Ping> pings) {
		return locations.upsertAll(
				pings.stream().map(Ping::riderId).toArray(UUID[]::new),
				pings.stream().map(ping -> ping.position().lat()).toArray(Double[]::new),
				pings.stream().map(ping -> ping.position().lng()).toArray(Double[]::new),
				pings.stream().map(Ping::recordedAt).toArray(Instant[]::new))
				.stream().map(RiderLocation::toPosition).toList();
	}

	@Override
	public Optional<RiderPosition> find(UUID riderId) {
		return locations.findById(riderId).map(RiderLocation::toPosition);
	}

	@Override
	public void placeOnline(List<UUID> riderIds, GeoPoint position) {
		if (!riderIds.isEmpty()) {
			locations.placeOnline(riderIds, position.lat(), position.lng());
		}
	}

}
