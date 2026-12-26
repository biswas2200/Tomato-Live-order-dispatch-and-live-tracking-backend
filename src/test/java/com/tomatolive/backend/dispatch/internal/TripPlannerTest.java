package com.tomatolive.backend.dispatch.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.tomatolive.backend.dispatch.internal.TripPlanner.Trip;
import com.tomatolive.backend.shared.GeoPoint;
import org.junit.jupiter.api.Test;

/** One thousandth of a degree north is about 111 metres. */
class TripPlannerTest {

	private static final GeoPoint OUTLET = new GeoPoint(12.970, 77.59);
	private static final GeoPoint NEAR = new GeoPoint(12.990, 77.59);
	private static final GeoPoint FAR = new GeoPoint(13.000, 77.59);
	private static final GeoPoint OPPOSITE = new GeoPoint(12.950, 77.59);

	private final TripPlanner planner = new TripPlanner(1000);

	@Test
	void theNearerCustomerOnTheSameWayComesFirst() {
		Trip trip = planner.plan(OUTLET, NEAR, FAR).orElseThrow();
		assertThat(trip.firstGoesFirst()).isTrue();
		assertThat(trip.extraMetres()).isLessThan(1);
		assertThat(planner.plan(OUTLET, FAR, NEAR).orElseThrow().firstGoesFirst()).isFalse();
	}

	@Test
	void customersInOppositeDirectionsShareNoTrip() {
		assertThat(planner.plan(OUTLET, NEAR, OPPOSITE)).isEmpty();
	}

	@Test
	void twoOrdersToTheSameAddressShareATrip() {
		assertThat(planner.plan(OUTLET, NEAR, NEAR).orElseThrow().extraMetres()).isZero();
	}

	@Test
	void theLimitDecides() {
		GeoPoint aside = new GeoPoint(12.990, 77.60);
		double extra = new TripPlanner(100_000).plan(OUTLET, NEAR, aside).orElseThrow().extraMetres();
		assertThat(extra).isBetween(500.0, 1500.0);
		assertThat(new TripPlanner((int) extra + 1).plan(OUTLET, NEAR, aside)).isPresent();
		assertThat(new TripPlanner((int) extra - 1).plan(OUTLET, NEAR, aside)).isEmpty();
	}

	@Test
	void anOrderWithoutAnAddressSharesNoTrip() {
		assertThat(planner.plan(OUTLET, NEAR, null)).isEmpty();
		assertThat(planner.plan(OUTLET, null, NEAR)).isEmpty();
	}

}
