package com.tomatolive.backend.payments.internal;

import com.tomatolive.backend.payments.internal.PaymentService.Event;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.ApiGroups;
import com.tomatolive.backend.shared.Refusals;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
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
	@Operation(operationId = "receivePayment", summary = "Pay for an order (signed event)", tags = ApiGroups.ORDER, description = """
			The payment provider calls this, not a person. It is signed instead of using a token, so the easiest way is this command in a terminal. Put in the order id and the exact total:

			```bash
			URL=https://tomato-live-b1va.onrender.com   # or http://localhost:8080
			SECRET=whsec_aiopen_r2_test                 # PAYMENT_WEBHOOK_SECRET of the server
			ORDER=paste-the-order-id; AMOUNT=360
			BODY="{\\"id\\":\\"evt_$(openssl rand -hex 8)\\",\\"type\\":\\"payment.succeeded\\",\\"data\\":{\\"order_id\\":\\"$ORDER\\",\\"amount\\":$AMOUNT}}"
			TIME=$(date +%s)
			SIGNATURE=$(printf '%s.%s' "$TIME" "$BODY" | openssl dgst -sha256 -hmac "$SECRET" | sed 's/.* //')
			curl "$URL/api/payments/webhook" -H 'Content-Type: application/json' -H "X-Signature: t=$TIME,v1=$SIGNATURE" -d "$BODY"
			```

			- `payment.succeeded` marks the order as `PAID`.
			- `payment.failed` cancels the order.
			- An event that was sent before answers 200 with `duplicate: true` and changes nothing.""")
	@SecurityRequirements
	@Refusals(withUsual = false, value = {
			"400 BAD_REQUEST: the body is not a valid event",
			"400 INCOMPLETE_EVENT: id, type, order id or amount is missing",
			"401 BAD_SIGNATURE: the signature is missing, wrong, or older than 5 minutes",
			"404 ORDER_NOT_FOUND: no such order",
			"422 AMOUNT_MISMATCH: the amount differs from the total of the order" })
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = "application/json", schema = @Schema(implementation = Event.class), examples = {
			@ExampleObject(name = "Payment", value = """
			{ "id": "evt_1", "type": "payment.succeeded", "data": { "order_id": "paste-the-order-id", "amount": 360 } }""") }))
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
