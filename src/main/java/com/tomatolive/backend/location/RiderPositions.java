package com.tomatolive.backend.location;

import com.tomatolive.backend.shared.GeoPoint;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads and sets rider positions. */
public interface RiderPositions {

	/** The last saved position of a rider, if they ever sent one. */
	Optional<RiderPosition> find(UUID riderId);

	/** Puts test riders online at one place. Their first real ping replaces it, and gives no speed. */
	void placeOnline(List<UUID> riderIds, GeoPoint position);

}
