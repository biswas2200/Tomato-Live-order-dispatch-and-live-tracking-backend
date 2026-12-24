package com.tomatolive.backend.handover.internal;

import com.tomatolive.backend.handover.OtpIssued;
import com.tomatolive.backend.orders.OrderDelivery;
import com.tomatolive.backend.orders.OrderEvents.OrderPickedUp;
import com.tomatolive.backend.orders.OrderLookup;
import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.CurrentUser;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Proves that the food reached the customer: the rider must enter the customer's code. */
@Service
@RequiredArgsConstructor
@Transactional
class HandoverService {

	private static final int MOST_TRIES = 3;
	private static final int MOST_RESENDS = 3;

	private final DeliveryOtpRepository otps;
	private final OtpCodes codes;
	private final HandoverProperties properties;
	private final OrderLookup orders;
	private final OrderDelivery delivery;
	private final ApplicationEventPublisher events;

	/** What came of a delivery attempt. */
	enum Outcome {
		DELIVERED, WRONG_CODE, LOCKED, EXPIRED
	}

	/** Issues the first code, in the same transaction as the pickup. */
	@EventListener
	public void on(OrderPickedUp event) {
		String code = codes.newCode();
		otps.issue(event.orderId(), codes.hash(event.orderId(), code), validSeconds());
		events.publishEvent(new OtpIssued(event.orderId(), code));
	}

	/**
	 * Checks the code and completes the order. A wrong code is an answer, not an
	 * exception, because the used-up try must be saved.
	 */
	public Outcome deliver(CurrentUser rider, UUID orderId, String code) {
		requireOnTheWay(rider, orderId);
		if (otps.useOneTry(orderId) == 0) {
			return otps.findById(orderId).orElseThrow().getAttempts() >= MOST_TRIES ? Outcome.LOCKED : Outcome.EXPIRED;
		}
		if (!codes.matches(orderId, code, otps.findById(orderId).orElseThrow().getOtpHash())) {
			return Outcome.WRONG_CODE;
		}
		otps.markUsed(orderId);
		delivery.confirm(orderId, rider.id());
		return Outcome.DELIVERED;
	}

	/** Sends the customer a new code and returns how many resends are left. */
	public int resend(CurrentUser customer, UUID orderId) {
		requireOnTheWay(customer, orderId);
		String code = codes.newCode();
		if (otps.replace(orderId, codes.hash(orderId, code), validSeconds()) == 0) {
			throw ApiException.conflict("RESEND_LIMIT", "No more codes can be sent for this order.");
		}
		events.publishEvent(new OtpIssued(orderId, code));
		return MOST_RESENDS - otps.findById(orderId).orElseThrow().getResendCount();
	}

	private void requireOnTheWay(CurrentUser user, UUID orderId) {
		if (orders.get(user, orderId).status() != OrderStatus.PICKED_UP) {
			throw ApiException.conflict("NOT_ON_THE_WAY", "The order is not on its way to the customer.");
		}
	}

	private double validSeconds() {
		return properties.validFor().toSeconds();
	}

}
