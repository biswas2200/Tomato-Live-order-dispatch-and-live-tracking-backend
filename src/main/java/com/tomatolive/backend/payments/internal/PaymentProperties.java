package com.tomatolive.backend.payments.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param webhookSecret   shared with the payment provider, from PAYMENT_WEBHOOK_SECRET
 * @param webhookMaxDrift how far an event's time may be from ours
 */
@ConfigurationProperties("payments")
record PaymentProperties(String webhookSecret, @DefaultValue("5m") Duration webhookMaxDrift) {

	PaymentProperties {
		if (webhookSecret == null || webhookSecret.isBlank()) {
			throw new IllegalArgumentException("payments.webhook-secret is missing. Set PAYMENT_WEBHOOK_SECRET.");
		}
	}

	@Override
	public String toString() {
		return "PaymentProperties[webhookSecret=hidden, webhookMaxDrift=" + webhookMaxDrift + "]";
	}

}
