package com.tomatolive.backend.dispatch.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.GeoPoint;
import com.tomatolive.backend.shared.Role;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/** Which rider is the best for an order. Distances are north of the outlet, in metres. */
class CandidateFinderTest extends IntegrationTest {

	@Autowired
	CandidateFinder finder;

	private UUID outlet;
	private CurrentUser nancy;
	private UUID order;

	@BeforeEach
	void aReadyOrder() {
		outlet = insertOutlet();
		nancy = insertUser(Role.CUSTOMER, null);
		order = insertOrder(outlet, nancy, "READY", null);
	}

	@Test
	void picksTheNearest() {
		riderAt(900);
		CurrentUser nearest = riderAt(200);
		riderAt(500);
		assertFound(nearest);
	}

	@Test
	void skipsRidersSilentForMoreThanSixtySeconds() {
		CurrentUser rider = riderAt(200);
		jdbc.sql("UPDATE rider_locations SET last_seen_at = now() - interval '58 seconds'").update();
		assertFound(rider);
		jdbc.sql("UPDATE rider_locations SET last_seen_at = now() - interval '61 seconds'").update();
		assertNobodyFound();
	}

	@Test
	void skipsRidersOutsideTheRadius() {
		riderAt(5100);
		assertNobodyFound();
		assertThat(find(7500, Set.of())).isPresent();
	}

	@Test
	void skipsRidersWhoAreNotApproved() {
		riderAt(200);
		jdbc.sql("UPDATE riders SET approval_status = 'PENDING'").update();
		assertNobodyFound();
	}

	@Test
	void skipsRidersOfAnotherFleet() {
		CurrentUser stranger = insertRider(insertOutlet(), 2);
		placeRider(stranger, 100);
		assertNobodyFound();
	}

	@Test
	void skipsRidersWhoCarryAllTheyCan() {
		CurrentUser rider = riderAt(200);
		insertOrder(outlet, nancy, "PICKED_UP", rider);
		assertFound(rider);
		insertOrder(outlet, nancy, "PICKED_UP", rider);
		assertNobodyFound();
	}

	@Test
	void countsLiveOffersAsIfTheyWereAccepted() {
		CurrentUser rider = riderAt(200);
		insertOffer(insertOrder(outlet, nancy, "READY", null), rider, "OFFERED", 30);
		assertFound(rider);
		insertOffer(insertOrder(outlet, nancy, "READY", null), rider, "OFFERED", 30);
		assertNobodyFound();
	}

	@Test
	void neverOffersTheSameOrderTwiceToOneRider() {
		insertOffer(order, riderAt(200), "EXPIRED", -1);
		CurrentUser second = riderAt(800);
		assertFound(second);
	}

	@Test
	void skipsRidersTheCallerRuledOut() {
		CurrentUser nearest = riderAt(200);
		CurrentUser second = riderAt(800);
		assertThat(find(5000, Set.of(nearest.id()))).contains(second.id());
	}

	@Test
	void theDatabaseAllowsOneLiveOfferPerOrder() {
		insertOffer(order, riderAt(200), "OFFERED", 30);
		CurrentUser other = riderAt(300);
		assertThatThrownBy(() -> insertOffer(order, other, "OFFERED", 30))
				.isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("offers_one_live_per_order");
	}

	@Test
	void usesTheDistanceIndexWithTenThousandRiders() {
		jdbc.sql("""
				INSERT INTO users (id, role, email, password_hash, name)
				SELECT gen_random_uuid(), 'RIDER', 'r' || n || '@example.com', 'x', 'R' FROM generate_series(1, 10000) n
				""").update();
		jdbc.sql("""
				INSERT INTO riders (id, fleet_id, approval_status, capacity)
				SELECT u.id, o.fleet_id, 'APPROVED', 2 FROM users u, outlets o WHERE u.role = 'RIDER'
				""").update();
		jdbc.sql("""
				INSERT INTO rider_locations (rider_id, position, recorded_at, last_seen_at)
				SELECT id, ST_SetSRID(ST_MakePoint(77.3 + random() * 0.6, 12.7 + random() * 0.6), 4326)::geography, now(), now()
				FROM riders
				""").update();
		jdbc.sql("ANALYZE").update();

		String plan = String.join("\n", jdbc.sql("EXPLAIN " + CandidateRepository.NEAREST_RIDER)
				.param("orderId", order).param("fleetId", fleet()).param("lat", 12.9716).param("lng", 77.5946)
				.param("radius", 5000).param("offlineAfter", 60.0).param("excluded", new UUID[0])
				.query(String.class).list());

		assertThat(plan).contains("rider_locations_position_idx")
				.doesNotContain("Seq Scan on rider_locations");
		assertThat(find(5000, Set.of())).isPresent();
	}

	private CurrentUser riderAt(int metresNorth) {
		CurrentUser rider = insertRider(outlet, 2);
		placeRider(rider, metresNorth);
		return rider;
	}

	private Optional<UUID> find(int radius, Set<UUID> excluded) {
		return finder.findNearest(order, fleet(), new GeoPoint(12.9716, 77.5946), radius, excluded);
	}

	private UUID fleet() {
		return jdbc.sql("SELECT fleet_id FROM outlets WHERE id = ?").param(outlet).query(UUID.class).single();
	}

	private void assertFound(CurrentUser rider) {
		assertThat(find(5000, Set.of())).contains(rider.id());
	}

	private void assertNobodyFound() {
		assertThat(find(5000, Set.of())).isEmpty();
	}

}
