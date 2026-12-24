package com.tomatolive.backend.accounts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jwt.SignedJWT;
import com.tomatolive.backend.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Signup and login, through the public API. */
class AccountServiceTest extends IntegrationTest {

	@Test
	void customerSignsUpAndLogsIn() throws Exception {
		String id = JsonPath.read(signupCustomer("Nancy@Example.com", "correct-horse")
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(), "$.id");

		String token = JsonPath.read(login("nancy@example.com", "correct-horse")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.expires_in").value(3600))
				.andReturn().getResponse().getContentAsString(), "$.token");

		var claims = SignedJWT.parse(token).getJWTClaimsSet();
		assertThat(claims.getSubject()).isEqualTo(id);
		assertThat(claims.getStringClaim("role")).isEqualTo("CUSTOMER");
		assertThat(claims.getClaim("outlet_id")).isNull();
	}

	@Test
	void riderSignsUpAsPendingAndTokenCarriesTheOutlet() throws Exception {
		UUID outlet = insertOutlet();

		String id = JsonPath.read(signupRider(outlet).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(), "$.id");

		assertThat(jdbc.sql("SELECT approval_status FROM riders WHERE id = ?::uuid").param(id)
				.query(String.class).single()).isEqualTo("PENDING");
		String token = JsonPath.read(login("patrick@example.com", "correct-horse")
				.andReturn().getResponse().getContentAsString(), "$.token");
		assertThat(SignedJWT.parse(token).getJWTClaimsSet().getStringClaim("outlet_id")).isEqualTo(outlet.toString());
	}

	@Test
	void riderSignupRefusesAnUnknownOutlet() throws Exception {
		signupRider(UUID.randomUUID()).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("OUTLET_NOT_FOUND"));
		assertThat(jdbc.sql("SELECT count(*) FROM users").query(Long.class).single()).isZero();
	}

	@Test
	void wrongPasswordAndUnknownEmailLookTheSame() throws Exception {
		signupCustomer("nancy@example.com", "correct-horse");

		String wrongPassword = login("nancy@example.com", "wrong-password").andExpect(status().isUnauthorized())
				.andReturn().getResponse().getContentAsString();
		String unknownEmail = login("nobody@example.com", "wrong-password").andExpect(status().isUnauthorized())
				.andReturn().getResponse().getContentAsString();

		assertThat(wrongPassword).isEqualTo(unknownEmail).contains("BAD_CREDENTIALS");
	}

	@Test
	void refusesADuplicateEmailInAnyLetterCase() throws Exception {
		signupCustomer("nancy@example.com", "correct-horse");
		signupCustomer("NANCY@example.com", "correct-horse").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
	}

	@Test
	void reportsEachInvalidField() throws Exception {
		signupCustomer("not-an-email", "short").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors.email").exists())
				.andExpect(jsonPath("$.errors.password").exists());
	}

	@Test
	void refusesAPasswordTooLongForTheHashInBytes() throws Exception {
		signupCustomer("nancy@example.com", "é".repeat(40)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors.password").exists());
	}

	@Test
	void refusesABodyThatIsNotJson() throws Exception {
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{oops"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("BAD_REQUEST"));
	}

	@Test
	void refusesTheHiddenNulCharacter() throws Exception {
		postJson("/api/auth/signup/customer", """
				{"email": "nul@example.com", "password": "correct-horse", "name": "a\\u0000b"}""")
				.andExpect(status().isBadRequest());
		login("a\\u0000b@example.com", "correct-horse").andExpect(status().isBadRequest());
	}

	@Test
	void tooManyWrongPasswordsBlockOnlyThatAccount() throws Exception {
		signupCustomer("blocked@example.com", "correct-horse");
		signupCustomer("free@example.com", "correct-horse");
		for (int i = 0; i < 10; i++) {
			login("blocked@example.com", "wrong-password").andExpect(status().isUnauthorized());
		}
		login("Blocked@example.com", "correct-horse").andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"))
				.andExpect(header().string("Retry-After", matchesPattern("[1-9][0-9]?")));
		login("free@example.com", "correct-horse").andExpect(status().isOk());
	}

	@Test
	void anUnknownEmailIsBlockedTheSameWay() throws Exception {
		for (int i = 0; i < 10; i++) {
			login("ghost@example.com", "wrong-password").andExpect(status().isUnauthorized());
		}
		login("ghost@example.com", "wrong-password").andExpect(status().isTooManyRequests());
	}

	@Test
	void aSuccessfulLoginClearsTheCount() throws Exception {
		signupCustomer("clumsy@example.com", "correct-horse");
		for (int round = 0; round < 3; round++) {
			for (int i = 0; i < 9; i++) {
				login("clumsy@example.com", "wrong-password").andExpect(status().isUnauthorized());
			}
			login("clumsy@example.com", "correct-horse").andExpect(status().isOk());
		}
	}

	private ResultActions signupCustomer(String email, String password) throws Exception {
		return postJson("/api/auth/signup/customer", """
				{"email": "%s", "password": "%s", "name": "Nancy"}""".formatted(email, password));
	}

	private ResultActions signupRider(UUID outlet) throws Exception {
		return postJson("/api/auth/signup/rider", """
				{"email": "patrick@example.com", "password": "correct-horse", "name": "Patrick", "outlet_id": "%s"}"""
				.formatted(outlet));
	}

	private ResultActions login(String email, String password) throws Exception {
		return postJson("/api/auth/login", """
				{"email": "%s", "password": "%s"}""".formatted(email, password));
	}

}
