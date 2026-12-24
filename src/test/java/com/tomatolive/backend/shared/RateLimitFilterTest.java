package com.tomatolive.backend.shared;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomatolive.backend.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** Signed-in people are counted by who they are, everybody else by network address. */
@TestPropertySource(properties = { "rate-limit.person.burst=3", "rate-limit.person.every=1h",
		"rate-limit.address.burst=2", "rate-limit.address.every=1h", "rate-limit.address-header=X-Real-Client" })
class RateLimitFilterTest extends IntegrationTest {

	@Test
	void aPersonIsStoppedAfterTheirBurstAndOthersAreNot() throws Exception {
		CurrentUser busy = insertUser(Role.CUSTOMER, null);
		String path = "/api/orders/" + UUID.randomUUID();
		for (int i = 0; i < 3; i++) {
			getAs(busy, path).andExpect(status().isNotFound());
		}
		getAs(busy, path).andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"))
				.andExpect(jsonPath("$.code").value("RATE_LIMITED"));
		getAs(insertUser(Role.CUSTOMER, null), path).andExpect(status().isNotFound());
	}

	@Test
	void strangersAreCountedByAddress() throws Exception {
		login("203.0.113.1").andExpect(status().isUnauthorized());
		login("203.0.113.1").andExpect(status().isUnauthorized());
		login("203.0.113.1").andExpect(status().isTooManyRequests());
		login("203.0.113.2").andExpect(status().isUnauthorized());
	}

	@Test
	void oneIpv6NetworkCountsAsOneAddress() throws Exception {
		login("2001:db8:1:2::1").andExpect(status().isUnauthorized());
		login("2001:db8:1:2::2").andExpect(status().isUnauthorized());
		login("2001:db8:1:2:ffff::3").andExpect(status().isTooManyRequests());
		login("2001:db8:1:3::1").andExpect(status().isUnauthorized());
	}

	@Test
	void paymentsHealthAndDocsAreNeverLimited() throws Exception {
		for (int i = 0; i < 5; i++) {
			mvc.perform(post("/api/payments/webhook").header("X-Real-Client", "203.0.113.9")
					.contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
			mvc.perform(get("/actuator/health/liveness").header("X-Real-Client", "203.0.113.9"))
					.andExpect(status().isOk());
		}
	}

	private ResultActions login(String address) throws Exception {
		return mvc.perform(post("/api/auth/login").header("X-Real-Client", address)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\": \"%s@example.com\", \"password\": \"x\"}".formatted(UUID.randomUUID())));
	}

}
