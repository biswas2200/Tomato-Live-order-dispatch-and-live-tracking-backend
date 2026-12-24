package com.tomatolive.backend.dispatch.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/** One order offered to one rider for a short time. */
@Entity
@Table(name = "offers")
@Getter
class Offer {

	@Id
	private UUID id;
	private UUID orderId;
	private UUID riderId;
	@Enumerated(EnumType.STRING)
	private OfferStatus status;
	private Instant expiresAt;
	private Instant createdAt;

}
