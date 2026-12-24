package com.tomatolive.backend.location;

import com.tomatolive.backend.shared.GeoPoint;
import java.time.Instant;
import java.util.UUID;

/** One position report from a rider's phone. */
public record Ping(UUID riderId, GeoPoint position, Instant recordedAt) {
}
