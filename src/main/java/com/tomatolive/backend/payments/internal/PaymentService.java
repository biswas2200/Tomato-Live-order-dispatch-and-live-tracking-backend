package com.tomatolive.backend.payments.internal;

import com.tomatolive.backend.orders.OrderPayments;
import com.tomatolive.backend.shared.ApiException;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies payment events to orders, each at most once. */
@Service
@RequiredArgsConstructor
class PaymentService {

	private static final String SUCCEEDED = "payment.succeeded";
	private static final String FAILED = "payment.failed";

	private final PaymentEventRepository processed;
	private final OrderPayments orders;

	/** The provider's message. Data is empty for event types we do not use. */
	record Event(String id, String type, Data data) {

		record Data(UUID orderId, BigDecimal amount) {
		}

	}

	/**
	 * Stores the event id and updates the order in one transaction. If the update
	 * is refused, the id is not stored either, so a corrected event can follow.
	 *
	 * @return false when this event was processed before
	 */
	@Transactional
	public boolean process(Event event) {
		if (isBlank(event.id()) || isBlank(event.type())) {
			throw incomplete();
		}
		boolean aboutPayment = event.type().equals(SUCCEEDED) || event.type().equals(FAILED);
		UUID orderId = event.data() == null ? null : event.data().orderId();
		if (aboutPayment && orderId == null) {
			throw incomplete();
		}
		if (processed.insertIfNew(event.id(), event.type(), orderId) == 0) {
			return false;
		}
		if (event.type().equals(SUCCEEDED)) {
			if (event.data().amount() == null) {
				throw incomplete();
			}
			orders.markPaid(orderId, event.data().amount());
		}
		else if (event.type().equals(FAILED)) {
			orders.markFailed(orderId);
		}
		return true;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static ApiException incomplete() {
		return new ApiException(HttpStatus.BAD_REQUEST, "INCOMPLETE_EVENT",
				"A payment event needs id, type, data.order_id and data.amount.");
	}

}
