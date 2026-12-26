package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.shared.ApiGroups;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Refusals;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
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

	@Operation(operationId = "askSupport", summary = "Ask about an order", tags = ApiGroups.WATCH, description = """
			Answers questions such as "Where is my order?" or "Why is it late?" from the real data of the order.

			**Do this last:** it needs a token and an order. Without `order_id` it uses the latest order of the customer. `answered_by` shows whether a language model or a fixed sentence answered.""")
	@Refusals({
			"404 ORDER_NOT_FOUND: no such order, or it is not yours" })
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
			@ExampleObject(name = "My latest order", value = """
			{ "question": "Where is my order?" }"""),
			@ExampleObject(name = "A certain order", value = """
			{ "question": "Why is my order late?", "order_id": "paste-the-order-id" }""") }))
	@PostMapping("/api/support/ask")
	SupportService.Answer ask(CurrentUser user, @Valid @RequestBody Question request) {
		return support.ask(user, request.question(), request.orderId());
	}

}
