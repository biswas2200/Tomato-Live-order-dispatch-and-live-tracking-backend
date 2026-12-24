package com.tomatolive.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.tomatolive.backend.accounts.TokenIssuer;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Base for tests that need the whole application and a real database.
 * Every test starts with empty tables. Tests are not wrapped in a transaction,
 * because races and after-commit events only happen with real commits.
 */
@SpringBootTest(properties = { "eval.enabled=true", "background.enabled=false",
		"rate-limit.address.burst=100000" })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTest {

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected JdbcClient jdbc;

	@Autowired
	protected TokenIssuer tokens;

	@BeforeEach
	void emptyAllTables() {
		String tables = jdbc.sql("""
				SELECT string_agg(quote_ident(tablename), ', ') FROM pg_tables
				WHERE schemaname = 'public' AND tablename NOT IN ('flyway_schema_history', 'spatial_ref_sys')
				""").query(String.class).optional().orElse(null);
		if (tables != null) {
			jdbc.sql("TRUNCATE " + tables + " CASCADE").update();
		}
	}

	/** Sends a JSON body without a token. */
	protected ResultActions postJson(String path, String body) throws Exception {
		return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	/** Inserts an outlet with its own fleet, in central Bengaluru. */
	protected UUID insertOutlet() {
		UUID fleet = UUID.randomUUID();
		UUID outlet = UUID.randomUUID();
		jdbc.sql("INSERT INTO fleets (id) VALUES (?)").param(fleet).update();
		jdbc.sql("""
				INSERT INTO outlets (id, fleet_id, name, location)
				VALUES (?, ?, 'Tomato Central', ST_SetSRID(ST_MakePoint(77.5946, 12.9716), 4326)::geography)
				""").params(outlet, fleet).update();
		return outlet;
	}

	/** Sends a JSON body as the given person. */
	protected ResultActions postJson(CurrentUser user, String path, String body) throws Exception {
		return mvc.perform(post(path).header("Authorization", bearer(user))
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	/** Reads a path as the given person. */
	protected ResultActions getAs(CurrentUser user, String path) throws Exception {
		return mvc.perform(get(path).header("Authorization", bearer(user)));
	}

	protected String bearer(CurrentUser user) {
		return "Bearer " + tokens.issue(user);
	}

	/** Inserts a user row and returns the matching signed-in person. */
	protected CurrentUser insertUser(Role role, UUID outletId) {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO users (id, role, email, password_hash, name, outlet_id) VALUES (?, ?, ?, 'x', 'Name', ?)")
				.params(id, role.name(), id + "@example.com", outletId).update();
		return new CurrentUser(id, role, outletId, false);
	}

	/** Inserts an approved rider of the outlet, with no orders yet. */
	protected CurrentUser insertRider(UUID outletId, int capacity) {
		CurrentUser rider = insertUser(Role.RIDER, outletId);
		jdbc.sql("""
				INSERT INTO riders (id, fleet_id, outlet_id, approval_status, capacity)
				SELECT ?, fleet_id, id, 'APPROVED', ? FROM outlets WHERE id = ?
				""").params(rider.id(), capacity, outletId).update();
		return rider;
	}

	protected int activeCount(CurrentUser rider) {
		return jdbc.sql("SELECT active_count FROM riders WHERE id = ?").param(rider.id()).query(Integer.class).single();
	}

	/** Inserts a paid order in the given state. A rider given here already carries it. */
	protected UUID insertOrder(UUID outletId, CurrentUser customer, String status, CurrentUser rider) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO orders (id, customer_id, outlet_id, rider_id, status, payment_status, total_amount,
				                    idempotency_key, dropoff_point, ready_at)
				VALUES (?, ?, ?, ?, ?, 'PAID', 100, ?, ST_SetSRID(ST_MakePoint(77.60, 12.98), 4326)::geography,
				        CASE WHEN ? IN ('READY', 'PICKED_UP', 'DELIVERED') THEN now() END)
				""").params(id, customer.id(), outletId, rider == null ? null : rider.id(), status, id.toString(), status)
				.update();
		if (rider != null) {
			jdbc.sql("UPDATE riders SET active_count = active_count + 1 WHERE id = ?").param(rider.id()).update();
		}
		return id;
	}

	protected String orderColumn(UUID orderId, String column) {
		return jdbc.sql("SELECT " + column + "::text FROM orders WHERE id = ?").param(orderId)
				.query((row, n) -> row.getString(1)).list().getFirst();
	}

	protected ResultActions moveOrder(CurrentUser user, UUID orderId, String status) throws Exception {
		return postJson(user, "/api/orders/" + orderId + "/status", "{\"status\": \"" + status + "\"}");
	}

	/** Puts a rider online, this many metres north of the test outlet. */
	protected void placeRider(CurrentUser rider, int metresNorth) {
		jdbc.sql("""
				INSERT INTO rider_locations (rider_id, position, recorded_at, last_seen_at)
				VALUES (?, ST_Project(ST_SetSRID(ST_MakePoint(77.5946, 12.9716), 4326)::geography, ?, 0), now(), now())
				""").params(rider.id(), metresNorth).update();
	}

	protected UUID insertOffer(UUID orderId, CurrentUser rider, String status, int secondsLeft) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO offers (id, order_id, rider_id, status, expires_at)
				VALUES (?, ?, ?, ?, now() + make_interval(secs => ?))
				""").params(id, orderId, rider.id(), status, secondsLeft).update();
		return id;
	}

}
