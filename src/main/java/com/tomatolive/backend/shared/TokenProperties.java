package com.tomatolive.backend.shared;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Signing key and lifetime of login tokens. The app refuses to start with a weak key. */
@ConfigurationProperties("token")
public record TokenProperties(String secret, @DefaultValue("1h") Duration lifetime) {

	private static final int MINIMUM_SECRET_BYTES = 32;

	public TokenProperties {
		if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MINIMUM_SECRET_BYTES) {
			throw new IllegalArgumentException("token.secret must have at least 32 bytes. Set TOKEN_SECRET.");
		}
	}

	/** The key used to sign and to check tokens. */
	public SecretKey key() {
		return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	@Override
	public String toString() {
		return "TokenProperties[secret=hidden, lifetime=" + lifetime + "]";
	}

}
