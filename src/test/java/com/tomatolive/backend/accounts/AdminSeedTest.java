package com.tomatolive.backend.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The first admin comes from configuration, never from public signup. */
class AdminSeedTest extends IntegrationTest {

	@Autowired
	AdminSeed seed;

	@Test
	void createsTheAdminOnceAndTheyCanLogIn() throws Exception {
		seed.createIfMissing("Ops@example.com", "correct-horse");
		seed.createIfMissing("ops@example.com", "another-password");

		assertThat(jdbc.sql("SELECT role FROM users").query(String.class).list()).containsExactly("ADMIN");
		postJson("/api/auth/login", "{\"email\": \"ops@example.com\", \"password\": \"correct-horse\"}")
				.andExpect(status().isOk());
	}

	@Test
	void doesNothingWithoutSettings() {
		seed.createIfMissing("", "");
		assertThat(jdbc.sql("SELECT count(*) FROM users").query(Long.class).single()).isZero();
	}

}
