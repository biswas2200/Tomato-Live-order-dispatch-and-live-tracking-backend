package com.tomatolive.backend.outlets;

import com.tomatolive.backend.shared.GeoPoint;
import java.util.UUID;

/** What other modules may know about an outlet. */
public record OutletView(UUID id, UUID fleetId, String name, GeoPoint location) {
}
