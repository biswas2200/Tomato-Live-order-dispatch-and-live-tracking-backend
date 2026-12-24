package com.tomatolive.backend.outlets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.GeoPoint;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OutletServiceTest extends IntegrationTest {

	@Autowired
	OutletDirectory outlets;

	@Test
	void readsAnOutletWithLatitudeAndLongitudeTheRightWayRound() {
		OutletView outlet = outlets.get(insertOutlet());
		assertThat(outlet.location()).isEqualTo(new GeoPoint(12.9716, 77.5946));
		assertThat(outlet.fleetId()).isNotNull();
	}

	@Test
	void refusesAnUnknownOutlet() {
		assertThatThrownBy(() -> outlets.get(UUID.randomUUID())).isInstanceOf(ApiException.class);
	}

}
