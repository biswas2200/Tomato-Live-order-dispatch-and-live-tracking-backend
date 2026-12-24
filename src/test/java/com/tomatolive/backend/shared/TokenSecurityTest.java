package com.tomatolive.backend.shared;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.tomatolive.backend.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** A protected path refuses every token that is missing, old or altered. */
class TokenSecurityTest extends IntegrationTest {

	@Autowired
	TokenProperties properties;

	@Test
	void refusesAMissingToken() throws Exception {
		assertRefused(mvc.perform(get("/api/anything")));
	}

	@Test
	void refusesAnExpiredToken() throws Exception {
		assertRefused(call(sign(properties.secret(), Instant.now().minus(Duration.ofMinutes(5)))));
	}

	@Test
	void refusesATokenSignedWithAnotherKey() throws Exception {
		assertRefused(call(sign("another-secret-that-is-long-enough-to-use", Instant.now().plusSeconds(600))));
	}

	@Test
	void acceptsAGoodTokenAndReportsAnUnknownPath() throws Exception {
		call(sign(properties.secret(), Instant.now().plusSeconds(600))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
	}

	@Test
	void saysHowToSignIn() throws Exception {
		mvc.perform(get("/api/anything")).andExpect(header().string("WWW-Authenticate", "Bearer"));
	}

	@Test
	void refusesASignedTokenWithMissingOrUnknownContent() throws Exception {
		String id = UUID.randomUUID().toString();
		Date later = Date.from(Instant.now().plusSeconds(600));
		assertRefused(call(sign(new JWTClaimsSet.Builder().subject(id).claim("role", "CUSTOMER"))));
		assertRefused(call(sign(new JWTClaimsSet.Builder().subject(id).claim("role", "KING").expirationTime(later))));
		assertRefused(call(sign(new JWTClaimsSet.Builder().subject(id).expirationTime(later))));
		assertRefused(call(sign(new JWTClaimsSet.Builder().subject("x").claim("role", "RIDER").expirationTime(later))));
	}

	private String sign(JWTClaimsSet.Builder claims) throws Exception {
		SignedJWT token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims.build());
		token.sign(new MACSigner(properties.secret()));
		return token.serialize();
	}

	@Test
	void refusesAShortSigningSecret() {
		assertThatThrownBy(() -> new TokenProperties("x".repeat(31), Duration.ofHours(1)))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("TOKEN_SECRET");
	}

	private void assertRefused(ResultActions result) throws Exception {
		result.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
				.andExpect(jsonPath("$.status").value(401));
	}

	private ResultActions call(String token) throws Exception {
		return mvc.perform(get("/api/anything").header("Authorization", "Bearer " + token));
	}

	private static String sign(String secret, Instant expiry) throws Exception {
		SignedJWT token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder()
				.subject(UUID.randomUUID().toString()).claim("role", "CUSTOMER").expirationTime(Date.from(expiry)).build());
		token.sign(new MACSigner(secret));
		return token.serialize();
	}

}
