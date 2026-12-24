package com.tomatolive.backend.payments.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/** A webhook event that was already processed. */
@Entity
@Table(name = "payment_events")
@Getter
class PaymentEvent {

	@Id
	private String eventId;
	private String eventType;
	private UUID orderId;
	private Instant receivedAt;

}
