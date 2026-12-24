package com.tomatolive.backend.shared;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

/** A place on the map, in degrees. */
public record GeoPoint(
		@NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
		@NotNull @DecimalMin("-180") @DecimalMax("180") Double lng) {

	private static final int WGS84 = 4326;
	private static final GeometryFactory FACTORY = new GeometryFactory(new PrecisionModel(), WGS84);

	/** Converts to the database type. PostGIS puts longitude first. */
	public Point toPoint() {
		return FACTORY.createPoint(new Coordinate(lng, lat));
	}

	/** Converts from the database type. Returns null for null. */
	public static GeoPoint from(Point point) {
		return point == null ? null : new GeoPoint(point.getY(), point.getX());
	}

}
