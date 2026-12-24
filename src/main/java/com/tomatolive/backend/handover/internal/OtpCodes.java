package com.tomatolive.backend.handover.internal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Makes delivery codes and hashes them together with the order, so a code fits one order only. */
@Component
class OtpCodes {

	private static final String ALGORITHM = "HmacSHA256";
	private static final int POSSIBLE_CODES = 1_000_000;

	private final SecureRandom random = new SecureRandom();
	private final SecretKeySpec key;

	OtpCodes(HandoverProperties properties) {
		this.key = new SecretKeySpec(properties.secret().getBytes(StandardCharsets.UTF_8), ALGORITHM);
	}

	String newCode() {
		return "%06d".formatted(random.nextInt(POSSIBLE_CODES));
	}

	String hash(UUID orderId, String code) {
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(key);
			return HexFormat.of().formatHex(mac.doFinal((orderId + ":" + code).getBytes(StandardCharsets.UTF_8)));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException(ALGORITHM + " is not available", e);
		}
	}

	/** Compares in constant time. */
	boolean matches(UUID orderId, String code, String storedHash) {
		return MessageDigest.isEqual(hash(orderId, code).getBytes(StandardCharsets.UTF_8),
				storedHash.getBytes(StandardCharsets.UTF_8));
	}

}
