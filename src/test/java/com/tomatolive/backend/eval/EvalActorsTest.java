package com.tomatolive.backend.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.tomatolive.backend.IntegrationTest;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/** The grader's hook. The body and the answer are copied from the brief. */
class EvalActorsTest extends IntegrationTest {

	private static final String NEAR = "\"near\": {\"lat\": 12.97, \"lng\": 77.59}";

	@Autowired
	JwtDecoder decoder;

	@Test
	void answersInTheExactShapeOfTheBrief() throws Exception {
		DocumentContext actors = create("{\"riders\": 3, \"restaurants\": 2, \"customers\": 4, " + NEAR
				+ ", \"rider_capacity\": 2}");

		assertThat(actors.<Map<String, Object>>read("$").keySet())
				.containsExactlyInAnyOrder("riders", "restaurants", "customers");
		assertThat(actors.<List<Map<String, Object>>>read("$.riders")).hasSize(3).allSatisfy(rider -> {
			assertThat(rider.keySet()).containsExactlyInAnyOrder("id", "token", "capacity");
			assertThat(rider.get("capacity")).isEqualTo(2);
		});
		assertThat(actors.<List<Map<String, Object>>>read("$.restaurants")).hasSize(2)
				.allSatisfy(r -> assertThat(r.keySet()).containsExactlyInAnyOrder("id", "token"));
		assertThat(actors.<List<Map<String, Object>>>read("$.customers")).hasSize(4)
				.allSatisfy(c -> assertThat(c.keySet()).containsExactlyInAnyOrder("id", "token"));
	}

	@Test
	void tokensCarryTheRightRoleAndIdentity() throws Exception {
		DocumentContext actors = create("{\"riders\": 1, \"restaurants\": 1, \"customers\": 1, " + NEAR + "}");

		CurrentUser rider = personIn(actors, "riders");
		assertThat(rider.role()).isEqualTo(Role.RIDER);
		assertThat(rider.id()).hasToString(actors.read("$.riders[0].id"));
		CurrentUser staff = personIn(actors, "restaurants");
		assertThat(staff.role()).isEqualTo(Role.OUTLET_STAFF);
		assertThat(staff.outletId()).hasToString(actors.read("$.restaurants[0].id"));
		CurrentUser customer = personIn(actors, "customers");
		assertThat(customer.role()).isEqualTo(Role.CUSTOMER);
		assertThat(customer.id()).hasToString(actors.read("$.customers[0].id"));
		assertThat(List.of(rider, staff, customer)).allMatch(CurrentUser::eval);
	}

	@Test
	void ridersAreApprovedAndShareOneFleetPerCall() throws Exception {
		String body = "{\"riders\": 2, \"restaurants\": 2, \"customers\": 0, " + NEAR + "}";
		create(body);
		assertThat(fleets()).hasSize(1);
		create(body);
		assertThat(fleets()).hasSize(2);
		assertThat(jdbc.sql("SELECT DISTINCT approval_status FROM riders").query(String.class).single())
				.isEqualTo("APPROVED");
	}

	@Test
	void ridersAndRestaurantsMadeInSeparateCallsStillMatch() throws Exception {
		create("{\"restaurants\": 1, " + NEAR + "}");
		create("{\"riders\": 1, " + NEAR + "}");
		assertThat(fleets()).hasSize(1);
	}

	@Test
	void refusesNegativeAndHugeCounts() throws Exception {
		postJson("/api/eval/actors", "{\"riders\": -1, " + NEAR + "}").andExpect(status().isBadRequest());
		postJson("/api/eval/actors", "{\"riders\": 100000, " + NEAR + "}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.riders").exists());
	}

	private DocumentContext create(String body) throws Exception {
		return JsonPath.parse(postJson("/api/eval/actors", body).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString());
	}

	private CurrentUser personIn(DocumentContext actors, String kind) {
		return CurrentUser.from(decoder.decode(actors.read("$." + kind + "[0].token")));
	}

	/** Fleets that hold both an outlet and a rider. */
	private List<UUID> fleets() {
		return jdbc.sql("SELECT DISTINCT o.fleet_id FROM outlets o JOIN riders r ON r.fleet_id = o.fleet_id")
				.query(UUID.class).list();
	}

}
