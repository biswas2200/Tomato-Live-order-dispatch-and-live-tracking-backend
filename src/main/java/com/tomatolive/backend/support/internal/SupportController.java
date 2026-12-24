package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.shared.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Questions about an order. */
@RestController
@RequiredArgsConstructor
class SupportController {

	private final SupportService support;

	record Question(@NotBlank @Size(max = 1000) String question, UUID orderId) {
	}

	@PostMapping("/api/support/ask")
	SupportService.Answer ask(CurrentUser user, @Valid @RequestBody Question request) {
		return support.ask(user, request.question(), request.orderId());
	}

}
