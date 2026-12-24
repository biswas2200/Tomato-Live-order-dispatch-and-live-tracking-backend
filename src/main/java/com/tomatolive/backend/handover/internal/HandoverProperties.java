package com.tomatolive.backend.handover.internal;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param secret   key for hashing codes, from HANDOVER_SECRET. Six digits are easy to
 *                 guess from a plain hash, so the hash must depend on a secret
 * @param validFor how long a code works. The limits of 3 tries and 3 resends are in the
 *                 database constraints
 */
@ConfigurationProperties("handover")
record HandoverProperties(String secret, @DefaultValue("15m") Duration validFor) {

	private static final int MINIMUM_SECRET_BYTES = 32;

	HandoverProperties {
		if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MINIMUM_SECRET_BYTES) {
			throw new IllegalArgumentException("handover.secret must have at least 32 bytes. Set HANDOVER_SECRET.");
		}
	}

	@Override
	public String toString() {
		return "HandoverProperties[secret=hidden, validFor=" + validFor + "]";
	}

}
