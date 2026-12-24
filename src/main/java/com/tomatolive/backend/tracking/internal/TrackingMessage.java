package com.tomatolive.backend.tracking.internal;

import com.tomatolive.backend.location.RiderPosition;
import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.PaymentStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** One event on a tracking stream: its name, and the data sent as JSON. */
record TrackingMessage(String name, Object data) {

	/** Tells a subscriber to close after everything before it was sent. */
	static final TrackingMessage END = new TrackingMessage("end", null);

	record StatusData(UUID orderId, OrderStatus status, PaymentStatus paymentStatus, UUID riderId) {
	}

	record PositionData(UUID riderId, double lat, double lng, Instant recordedAt) {
	}

	record EtaData(long seconds, Instant arrivesAt) {
	}

	record OtpData(String otp) {
	}

	static TrackingMessage status(OrderView order) {
		return new TrackingMessage("status",
				new StatusData(order.id(), order.status(), order.paymentStatus(), order.riderId()));
	}

	static TrackingMessage position(RiderPosition rider) {
		return new TrackingMessage("position", new PositionData(rider.riderId(), rider.position().lat(),
				rider.position().lng(), rider.recordedAt()));
	}

	static TrackingMessage eta(Duration left, Instant now) {
		return new TrackingMessage("eta", new EtaData(left.toSeconds(), now.plus(left)));
	}

	static TrackingMessage otp(String code) {
		return new TrackingMessage("handover_otp", new OtpData(code));
	}

}
