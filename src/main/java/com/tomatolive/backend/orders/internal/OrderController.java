package com.tomatolive.backend.orders.internal;

import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.internal.OrderService.CreateResult;
import com.tomatolive.backend.shared.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The order API. */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
class OrderController {

	private final OrderService orders;

	/** Answers 201 for a new order and 200 for a repeated key. */
	@PostMapping
	@PreAuthorize("hasRole('CUSTOMER')")
	ResponseEntity<OrderView> create(CurrentUser user, @RequestHeader("Idempotency-Key") String key,
			@Valid @RequestBody CreateOrderRequest request) {
		CreateResult result = orders.create(user, key, request);
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.order());
	}

	@GetMapping("/{id}")
	OrderView get(CurrentUser user, @PathVariable UUID id) {
		return orders.get(user, id);
	}

}
