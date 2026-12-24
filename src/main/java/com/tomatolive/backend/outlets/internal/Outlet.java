package com.tomatolive.backend.outlets.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import org.locationtech.jts.geom.Point;

/** A Tomato outlet. */
@Entity
@Table(name = "outlets")
@Getter
class Outlet {

	@Id
	private UUID id;
	private UUID fleetId;
	private String name;
	@Column(columnDefinition = "geography(Point, 4326)")
	private Point location;

}
