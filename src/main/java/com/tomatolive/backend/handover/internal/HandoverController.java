package com.tomatolive.backend.handover.internal;

import com.tomatolive.backend.orders.OrderLookup;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.CurrentUser;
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

	@PostMapping("/handover-otp/resend")
	@PreAuthorize("hasRole('CUSTOMER')")
	ResendResult resend(CurrentUser user, @PathVariable UUID id) {
		return new ResendResult(handover.resend(user, id));
	}

}
