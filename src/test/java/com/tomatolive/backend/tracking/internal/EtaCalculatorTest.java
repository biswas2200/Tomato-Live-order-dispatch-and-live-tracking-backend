package com.tomatolive.backend.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.shared.GeoPoint;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The ETA formula. 0.01 degrees of latitude is about 1112 metres. */
class EtaCalculatorTest {

	private static final GeoPoint RIDER = new GeoPoint(12.96, 77.59);
	private static final GeoPoint OUTLET = new GeoPoint(12.97, 77.59);
	private static final GeoPoint HOME = new GeoPoint(12.99, 77.59);

	private final EtaCalculator eta = new EtaCalculator(
			new TrackingProperties(1.4, 6, 2, Duration.ofSeconds(15), Duration.ofHours(1)));

	@Test
	void beforePickupTheRiderGoesToTheOutletFirst() {
		// 1112 m to the outlet and 2224 m to the customer, times 1.4, at 10 m/s
		assertSeconds(467, OrderStatus.READY, RIDER, 10.0, HOME);
	}

	@Test
	void afterPickupOnlyTheWayToTheCustomerCounts() {
		assertSeconds(467, OrderStatus.PICKED_UP, RIDER, 10.0, HOME);
		assertSeconds(311, OrderStatus.PICKED_UP, OUTLET, 10.0, HOME);
		assertSeconds(0, OrderStatus.PICKED_UP, HOME, 10.0, HOME);
	}

	@Test
	void usesTheDefaultSpeedUntilTheRidersOwnIsKnown() {
		assertSeconds(778, OrderStatus.READY, RIDER, null, HOME);
	}

	@Test
	void aRiderWhoStandsStillStillGetsAnEstimate() {
		assertSeconds(2335, OrderStatus.READY, RIDER, 0.0, HOME);
	}

	@Test
	void withoutADropoffOnlyTheWayToTheOutletIsKnown() {
		assertSeconds(156, OrderStatus.READY, RIDER, 10.0, null);
		assertThat(eta.estimate(OrderStatus.PICKED_UP, RIDER, 10.0, OUTLET, null, null)).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(names = { "READY", "PICKED_UP" }, mode = EnumSource.Mode.EXCLUDE)
	void thereIsNoEstimateWhenNobodyIsRiding(OrderStatus status) {
		assertThat(eta.estimate(status, RIDER, 10.0, OUTLET, HOME, null)).isEmpty();
	}

	private void assertSeconds(long expected, OrderStatus status, GeoPoint rider, Double speed, GeoPoint dropoff) {
		assertThat(eta.estimate(status, rider, speed, OUTLET, dropoff, null).orElseThrow().toSeconds())
				.isBetween(expected - 2, expected + 2);
	}

}
