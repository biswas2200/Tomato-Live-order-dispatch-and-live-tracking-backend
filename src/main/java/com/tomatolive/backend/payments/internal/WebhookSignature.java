package com.tomatolive.backend.payments.internal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Checks the X-Signature header: t=&lt;unix seconds&gt;,v1=&lt;hex HMAC-SHA256 of
 * "t.body"&gt;. The time is part of the signed text, so an old event cannot be
 * sent again with a new time.
 */
@Component
class WebhookSignature {

	private static final String ALGORITHM = "HmacSHA256";
	private static final Pattern HEADER = Pattern.compile("\\s*t=(\\d{1,12})\\s*,\\s*v1=([0-9a-fA-F]{64})\\s*");

	private final SecretKeySpec key;
	private final Duration maxDrift;
	private final Clock clock;

	WebhookSignature(PaymentProperties properties, Clock clock) {
		this.key = new SecretKeySpec(properties.webhookSecret().getBytes(StandardCharsets.UTF_8), ALGORITHM);
		this.maxDrift = properties.webhookMaxDrift();
		this.clock = clock;
	}

	/** True when the header is well formed, recent, and signed with our secret for exactly this body. */
	boolean isValid(String header, byte[] body) {
		Matcher parts = HEADER.matcher(header == null ? "" : header);
		if (!parts.matches()) {
			return false;
		}
		long sentAt = Long.parseLong(parts.group(1));
		boolean recent = Math.abs(clock.instant().getEpochSecond() - sentAt) <= maxDrift.toSeconds();
		byte[] claimed = HexFormat.of().parseHex(parts.group(2));
		// Constant-time comparison: the answer must not reveal how many bytes matched.
		return MessageDigest.isEqual(hmac(sentAt, body), claimed) && recent;
	}

	/** Builds a header the way the provider does. */
	String sign(long unixSeconds, byte[] body) {
		return "t=" + unixSeconds + ",v1=" + HexFormat.of().formatHex(hmac(unixSeconds, body));
	}

	private byte[] hmac(long unixSeconds, byte[] body) {
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(key);
			mac.update((unixSeconds + ".").getBytes(StandardCharsets.UTF_8));
			return mac.doFinal(body);
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(ALGORITHM + " is not available", e);
		}
	}

}
