package com.tomatolive.backend.location.internal;

import com.tomatolive.backend.location.RiderPosition;
import com.tomatolive.backend.shared.GeoPoint;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.locationtech.jts.geom.Point;

/** The stored current position of a rider. */
@Entity
@Table(name = "rider_locations")
@Getter
class RiderLocation {

	@Id
	private UUID riderId;
	@Column(columnDefinition = "geography(Point, 4326)")
	private Point position;
	private Double speedMps;
	private Instant recordedAt;
	private Instant lastSeenAt;

	RiderPosition toPosition() {
		return new RiderPosition(riderId, GeoPoint.from(position), speedMps, recordedAt);
	}

}
