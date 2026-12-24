package com.tomatolive.backend.accounts;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tomatolive.backend.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** Checks that the database itself refuses bad account rows. */
class AccountsSchemaTest extends IntegrationTest {

	@Test
	void refusesADuplicateEmail() {
		insertUser("CUSTOMER", "nancy@example.com", null);
		assertRefused("users_email_key", () -> insertUser("CUSTOMER", "nancy@example.com", null));
	}

	@Test
	void refusesOutletStaffWithoutAnOutlet() {
		assertRefused("users_staff_has_outlet", () -> insertUser("OUTLET_STAFF", "staff@example.com", null));
	}

	@Test
	void refusesAnActiveCountAboveCapacity() {
		assertRefused("riders_active_within_capacity", () -> insertRider(2, 3));
	}

	@Test
	void refusesANegativeActiveCount() {
		assertRefused("riders_active_not_negative", () -> insertRider(2, -1));
	}

	private void assertRefused(String constraint, Runnable insert) {
		assertThatThrownBy(insert::run).isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining(constraint);
	}

	private UUID insertUser(String role, String email, UUID outletId) {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO users (id, role, email, password_hash, name, outlet_id) VALUES (?, ?, ?, 'x', 'Name', ?)")
				.params(id, role, email, outletId).update();
		return id;
	}

	private void insertRider(int capacity, int activeCount) {
		UUID fleet = UUID.randomUUID();
		jdbc.sql("INSERT INTO fleets (id) VALUES (?)").param(fleet).update();
		UUID user = insertUser("RIDER", "patrick@example.com", null);
		jdbc.sql("INSERT INTO riders (id, fleet_id, capacity, active_count) VALUES (?, ?, ?, ?)")
				.params(user, fleet, capacity, activeCount).update();
	}

}
