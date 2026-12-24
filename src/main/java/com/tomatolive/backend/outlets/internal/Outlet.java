package com.tomatolive.backend.outlets.internal;

import com.tomatolive.backend.shared.NewRow;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.locationtech.jts.geom.Point;

/** A Tomato outlet. */
@Entity
@Table(name = "outlets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class Outlet extends NewRow {

	private UUID fleetId;
	private String name;
	@Column(columnDefinition = "geography(Point, 4326)")
	private Point location;

	Outlet(UUID fleetId, String name, Point location) {
		super(UUID.randomUUID());
		this.fleetId = fleetId;
		this.name = name;
		this.location = location;
	}

}
