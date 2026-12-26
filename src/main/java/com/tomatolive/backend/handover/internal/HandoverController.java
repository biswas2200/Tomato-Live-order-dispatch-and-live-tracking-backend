package com.tomatolive.backend.handover.internal;

import com.tomatolive.backend.orders.OrderLookup;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.ApiGroups;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Refusals;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Delivery confirmation with the customer's code. */
@RestController
@RequestMapping("/api/orders/{id}")
@RequiredArgsConstructor
class HandoverController {

	private final HandoverService handover;
	private final OrderLookup orders;

	record DeliverRequest(@NotNull @Pattern(regexp = "[0-9]{6}", message = "must be 6 digits") String otp) {
	}

	record ResendResult(int resendsLeft) {
	}

	@Operation(operationId = "deliverWithCode", summary = "Way B: deliver with the customer's code", tags = ApiGroups.HANDOVER, description = """
			The customer sees the 6-digit code on the live stream after pickup and tells it to the rider. It is valid for 15 minutes and three tries.

			Way A does not need this: test orders are delivered with `DELIVERED` at the status endpoint.""")
	@Refusals({
			"404 ORDER_NOT_FOUND: no such order, or it is not yours",
			"409 NOT_ON_THE_WAY: the order is not picked up, or already delivered",
			"409 OTP_EXPIRED: the code is too old, the customer asks for a new one",
			"409 OTP_LOCKED: too many wrong tries, the customer asks for a new code",
			"422 WRONG_OTP: the code is wrong" })
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
			@ExampleObject(name = "Code from the stream", value = """
			{ "otp": "123456" }""") }))
	@PostMapping("/deliver")
	@PreAuthorize("hasRole('RIDER')")
	OrderView deliver(CurrentUser user, @PathVariable UUID id, @Valid @RequestBody DeliverRequest request) {
		return switch (handover.deliver(user, id, request.otp())) {
			case DELIVERED -> orders.get(user, id);
			case WRONG_CODE -> throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "WRONG_OTP", "The code is wrong.");
			case LOCKED -> throw ApiException.conflict("OTP_LOCKED",
					"Too many wrong tries. The customer must ask for a new code.");
			case EXPIRED -> throw ApiException.conflict("OTP_EXPIRED",
					"The code is too old. The customer must ask for a new one.");
		};
	}

	@Operation(operationId = "resendCode", summary = "Send the customer a new code", tags = ApiGroups.HANDOVER, description = """
			The new code appears on the live stream, so keep it open. The old code stops working.""")
	@Refusals({
			"404 ORDER_NOT_FOUND: no such order, or it is not yours",
			"409 NOT_ON_THE_WAY: the order is not picked up, or already delivered",
			"409 RESEND_LIMIT: no more codes for this order" })
	@PostMapping("/handover-otp/resend")
	@PreAuthorize("hasRole('CUSTOMER')")
	ResendResult resend(CurrentUser user, @PathVariable UUID id) {
		return new ResendResult(handover.resend(user, id));
	}

}
