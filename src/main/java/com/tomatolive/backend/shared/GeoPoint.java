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

	private static final double EARTH_RADIUS_METRES = 6_371_000;
	private static final int WGS84 = 4326;
	private static final GeometryFactory FACTORY = new GeometryFactory(new PrecisionModel(), WGS84);

	/** Converts to the database type. PostGIS puts longitude first. */
	public Point toPoint() {
		return FACTORY.createPoint(new Coordinate(lng, lat));
	}

	/** The straight way in metres, by the haversine formula. */
	public double metresTo(GeoPoint other) {
		double halfLat = Math.toRadians(other.lat - lat) / 2;
		double halfLng = Math.toRadians(other.lng - lng) / 2;
		double h = Math.pow(Math.sin(halfLat), 2)
				+ Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(other.lat)) * Math.pow(Math.sin(halfLng), 2);
		return 2 * EARTH_RADIUS_METRES * Math.asin(Math.min(1, Math.sqrt(h)));
	}

	/** Converts from the database type. Returns null for null. */
	public static GeoPoint from(Point point) {
		return point == null ? null : new GeoPoint(point.getY(), point.getX());
	}

}
