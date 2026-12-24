package com.tomatolive.backend.payments.internal;

import com.tomatolive.backend.payments.internal.PaymentService.Event;
import com.tomatolive.backend.shared.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Receives signed events from the payment provider. */
@RestController
@RequiredArgsConstructor
class PaymentWebhookController {

	private final WebhookSignature signature;
	private final PaymentService payments;
	private final JsonMapper json;

	record Receipt(boolean received, boolean duplicate) {
	}

	/** Checks the signature over the raw bytes before reading them, and answers 200 to a replay. */
	@PostMapping("/api/payments/webhook")
	Receipt receive(@RequestHeader(name = "X-Signature", required = false) String header, @RequestBody byte[] body) {
		if (!signature.isValid(header, body)) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_SIGNATURE", "The signature is missing, wrong or too old.");
		}
		return new Receipt(true, !payments.process(read(body)));
	}

	private Event read(byte[] body) {
		try {
			Event event = json.readValue(body, Event.class);
			if (event != null) {
				return event;
			}
		}
		catch (JacksonException e) {
			// Refused below, like the JSON text "null".
		}
		throw new ApiException(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "The body is not a valid event.");
	}

}
