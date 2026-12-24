package com.tomatolive.backend.handover.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/** The current delivery code of an order, as a hash. */
@Entity
@Table(name = "delivery_otps")
@Getter
class DeliveryOtp {

	@Id
	private UUID orderId;
	private String otpHash;
	private Instant issuedAt;
	private Instant expiresAt;
	private int attempts;
	private int resendCount;
	private Instant usedAt;

}
