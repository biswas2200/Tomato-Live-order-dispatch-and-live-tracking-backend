package com.tomatolive.backend.payments.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** The signature check alone, with a clock that stands still. */
class WebhookSignatureTest {

	private static final long NOW = 1_700_000_000L;
	private static final byte[] BODY = "{\"id\":\"evt_1\"}".getBytes(StandardCharsets.UTF_8);
	/** Worked out with: printf '1700000000.{"id":"evt_1"}' | openssl dgst -sha256 -hmac whsec_aiopen_r2_test */
	private static final String KNOWN_GOOD = "af1e9a103aaecca2c6f22e35b3ef60bc020b9dd3dbb4607e07de5c0fe2a598e6";

	private final WebhookSignature signature = new WebhookSignature(
			new PaymentProperties("whsec_aiopen_r2_test", Duration.ofMinutes(5)),
			Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC));

	@Test
	void acceptsASignatureMadeByAnotherTool() {
		assertThat(signature.isValid("t=" + NOW + ",v1=" + KNOWN_GOOD, BODY)).isTrue();
		assertThat(signature.isValid("t=" + NOW + ", v1=" + KNOWN_GOOD.toUpperCase(), BODY)).isTrue();
	}

	@Test
	void refusesAnAlteredBodyOrTime() {
		assertThat(signature.isValid("t=" + NOW + ",v1=" + KNOWN_GOOD, "{\"id\":\"evt_2\"}".getBytes())).isFalse();
		assertThat(signature.isValid("t=" + (NOW + 1) + ",v1=" + KNOWN_GOOD, BODY)).isFalse();
	}

	@Test
	void refusesAnotherSecret() {
		var other = new WebhookSignature(new PaymentProperties("whsec_other", Duration.ofMinutes(5)),
				Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC));
		assertThat(other.isValid("t=" + NOW + ",v1=" + KNOWN_GOOD, BODY)).isFalse();
	}

	@Test
	void acceptsFiveMinutesEitherWayAndNothingBeyond() {
		assertThat(signature.isValid(signature.sign(NOW - 300, BODY), BODY)).isTrue();
		assertThat(signature.isValid(signature.sign(NOW + 300, BODY), BODY)).isTrue();
		assertThat(signature.isValid(signature.sign(NOW - 301, BODY), BODY)).isFalse();
		assertThat(signature.isValid(signature.sign(NOW + 301, BODY), BODY)).isFalse();
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "nonsense", "t=1700000000", "v1=abcd", "t=,v1=", "t=abc,v1=00", "t=1700000000,v1=zz",
			"t=99999999999999999999,v1=00" })
	void refusesMalformedHeaders(String header) {
		assertThat(signature.isValid(header, BODY)).isFalse();
	}

}
