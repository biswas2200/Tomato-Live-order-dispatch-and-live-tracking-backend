package com.tomatolive.backend.location;

import java.util.List;

/** New positions were saved. Published after the commit. */
public record PositionsUpdated(List<RiderPosition> positions) {
}
