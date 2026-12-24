package com.tomatolive.backend.handover;

import java.util.UUID;

/** A new delivery code for the customer. It exists only in memory, on its way to the customer's stream. */
public record OtpIssued(UUID orderId, String code) {

	/** Keeps the code out of logs. */
	@Override
	public String toString() {
		return "OtpIssued[orderId=" + orderId + ", code=hidden]";
	}

}
