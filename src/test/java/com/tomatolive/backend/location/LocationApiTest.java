package com.tomatolive.backend.location;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.GeoPoint;
import com.tomatolive.backend.shared.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Pings from the API down to the stored row. */
class LocationApiTest extends IntegrationTest {

	/** About 111 metres of latitude. */
	private static final double STEP = 0.001;

	@Autowired
	LocationBuffer buffer;

	@Autowired
	RiderPositions positions;

	private CurrentUser patrick;

	@BeforeEach
	void aRider() {
		patrick = insertRider(insertOutlet(), 2);
	}

	@Test
	void aPingIsStoredAfterTheFlush() throws Exception {
		ping(patrick, "{\"lat\": 12.97, \"lng\": 77.59}").andExpect(status().isAccepted());
		buffer.flush();
		assertThat(positions.find(patrick.id()).orElseThrow().position()).isEqualTo(new GeoPoint(12.97, 77.59));
		assertThat(jdbc.sql("SELECT last_seen_at > now() - interval '5 seconds' FROM rider_locations")
				.query(Boolean.class).single()).isTrue();
	}

	@Test
	void theTimestampMayBeIsoTextOrUnixTime() throws Exception {
		long now = Instant.now().getEpochSecond();
		for (String time : List.of("\"" + Instant.ofEpochSecond(now) + "\"", "" + now, "" + now * 1000)) {
			ping(patrick, "{\"lat\": 12.97, \"lng\": 77.59, \"timestamp\": " + time + "}").andExpect(status().isAccepted());
			buffer.flush();
			assertThat(positions.find(patrick.id()).orElseThrow().recordedAt()).isEqualTo(Instant.ofEpochSecond(now));
		}
	}

	@Test
	void ridersReportOnlyTheirOwnPosition() throws Exception {
		CurrentUser other = insertRider(insertOutlet(), 2);
		postJson(other, "/api/riders/" + patrick.id() + "/location", "{\"lat\": 1, \"lng\": 1}")
				.andExpect(status().isForbidden());
		postJson(insertUser(Role.CUSTOMER, null), "/api/riders/" + patrick.id() + "/location", "{\"lat\": 1, \"lng\": 1}")
				.andExpect(status().isForbidden());
	}

	@ParameterizedTest
	@ValueSource(strings = { "{\"lat\": 91, \"lng\": 0}", "{\"lat\": 0, \"lng\": -181}", "{\"lat\": 12}", "{}",
			"{\"lat\": \"NaN\", \"lng\": 0}", "{\"lat\": 1, \"lng\": 1, \"timestamp\": \"yesterday\"}" })
	void refusesBadPings(String body) throws Exception {
		ping(patrick, body).andExpect(status().isBadRequest());
	}

	@Test
	void refusesPingsFromTheFutureOrTooOld() throws Exception {
		pingAt(Instant.now().plusSeconds(30)).andExpect(status().isBadRequest());
		pingAt(Instant.now().minusSeconds(61)).andExpect(status().isBadRequest());
		pingAt(Instant.now().minusSeconds(50)).andExpect(status().isAccepted());
	}

	@Test
	void anOlderPingNeverOverwritesANewerPosition() {
		Instant now = Instant.now();
		save(12.97, now);
		save(10.00, now.minusSeconds(10));
		assertThat(positions.find(patrick.id()).orElseThrow().position().lat()).isEqualTo(12.97);
	}

	@Test
	void speedIsSmoothedOverPings() {
		Instant start = Instant.now().minusSeconds(40);
		save(12.970, start);
		assertThat(speed()).isNull();
		save(12.970 + STEP, start.plusSeconds(10));
		assertThat(speed()).isCloseTo(11.06, within(0.1));
		save(12.970 + STEP, start.plusSeconds(20));
		assertThat(speed()).isCloseTo(11.06 * 0.7, within(0.1));
	}

	@Test
	void aLongSilenceOrAJumpGivesNoAbsurdSpeed() {
		Instant now = Instant.now();
		save(12.97, now.minusSeconds(100));
		save(13.97, now.minusSeconds(10));
		assertThat(speed()).isNull();
		save(14.97, now);
		assertThat(speed()).isLessThanOrEqualTo(40.0);
	}

	@Test
	void pingsOfUnknownRidersAreDroppedWithoutHurtingOthers() {
		buffer.add(new Ping(UUID.randomUUID(), new GeoPoint(1.0, 1.0), Instant.now()));
		save(12.97, Instant.now());
		assertThat(positions.find(patrick.id())).isPresent();
	}

	@Test
	void testRidersStartOnlineWhereTheyWereAskedFor() throws Exception {
		postJson("/api/eval/actors", "{\"riders\": 2, \"restaurants\": 1, \"near\": {\"lat\": 12.5, \"lng\": 77.5}}")
				.andExpect(status().isOk());
		assertThat(jdbc.sql("""
				SELECT count(*) FROM rider_locations
				WHERE last_seen_at > now() - interval '5 seconds' AND ST_Y(position::geometry) = 12.5
				""").query(Long.class).single()).isEqualTo(2);
	}

	private ResultActions ping(CurrentUser rider, String body) throws Exception {
		return postJson(rider, "/api/riders/" + rider.id() + "/location", body);
	}

	private ResultActions pingAt(Instant time) throws Exception {
		return ping(patrick, "{\"lat\": 12.97, \"lng\": 77.59, \"timestamp\": \"" + time + "\"}");
	}

	private void save(double lat, Instant time) {
		buffer.add(new Ping(patrick.id(), new GeoPoint(lat, 77.59), time));
		buffer.flush();
	}

	private Double speed() {
		return positions.find(patrick.id()).orElseThrow().speedMps();
	}

}
