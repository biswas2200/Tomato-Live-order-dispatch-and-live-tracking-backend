package com.tomatolive.backend.location;

import com.tomatolive.backend.shared.GeoPoint;
import java.time.Instant;
import java.util.UUID;

/** Where a rider is now. The speed is null until two recent pings are known. */
public record RiderPosition(UUID riderId, GeoPoint position, Double speedMps, Instant recordedAt) {
}
