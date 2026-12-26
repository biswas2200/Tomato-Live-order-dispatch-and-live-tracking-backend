package com.tomatolive.backend.orders.internal;

import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.internal.OrderService.CreateResult;
import com.tomatolive.backend.shared.ApiGroups;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Refusals;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
	private final OrderTransitionService transitions;

	/** Answers 201 for a new order and 200 for a repeated key. */
	@Operation(operationId = "placeOrder", summary = "Place an order", tags = ApiGroups.ORDER, description = """
			The order starts as `PLACED` with payment `PENDING`. Next it must be paid.

			Choose any text as `Idempotency-Key`, a new one for each order. Sending the same key again returns the same order instead of a second one.

			With a price for every item the server adds up the total. Otherwise send `total`.""")
	@ApiResponse(responseCode = "201", description = "The new order", useReturnTypeSchema = true)
	@ApiResponse(responseCode = "200", description = "This key was used before: the order from then", useReturnTypeSchema = true)
	@Refusals({
			"404 OUTLET_NOT_FOUND: no such restaurant",
			"422 IDEMPOTENCY_KEY_REUSED: this key belongs to a different order" })
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
			@ExampleObject(name = "Way A: put in the restaurant id", value = """
			{ "restaurant_id": "paste-the-restaurant-id", "items": [{ "name": "Thali", "price": 180, "quantity": 2 }], "dropoff": { "lat": 12.98, "lng": 77.6 } }"""),
			@ExampleObject(name = "Way B: demo restaurant", value = """
			{ "restaurant_id": "00000000-0000-4000-8000-000000000002", "items": [{ "name": "Thali", "price": 180, "quantity": 2 }], "dropoff": { "lat": 12.98, "lng": 77.6 } }""") }))
	@PostMapping
	@PreAuthorize("hasRole('CUSTOMER')")
	ResponseEntity<OrderView> create(CurrentUser user, @RequestHeader("Idempotency-Key") String key,
			@Valid @RequestBody CreateOrderRequest request) {
		CreateResult result = orders.create(user, key, request);
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.order());
	}

	@Operation(operationId = "readOrder", summary = "Read an order", tags = ApiGroups.ORDER, description = """
			For its customer, its rider, its restaurant (once it is paid) and an admin. Everybody else gets 404.

			`trip` is filled when one rider delivers this order together with another one. `stop` says whether it comes first or second.""")
	@Refusals({
			"404 ORDER_NOT_FOUND: no such order, or it is not yours" })
	@GetMapping("/{id}")
	OrderView get(CurrentUser user, @PathVariable UUID id) {
		return orders.get(user, id);
	}

	record StatusRequest(@NotNull OrderStatus status, @Size(max = 500) String reason) {
	}

	/** Moves an order along. The caller's role decides which moves are open to them. */
	@Operation(operationId = "changeStatus", summary = "Move an order to its next status", tags = ApiGroups.STATUS, description = """
			The way of an order: `PLACED`, `ACCEPTED`, `READY`, `PICKED_UP`, `DELIVERED`. No step can be left out.

			- **Restaurant:** `ACCEPTED` (only when paid), then `READY`, which starts the search for a rider.
			- **Rider who took the order:** `PICKED_UP`. Then `DELIVERED` for orders of test people (way A). In way B the rider uses `POST /api/orders/{id}/deliver` with the customer's code.
			- **Customer or restaurant:** `CANCELLED`, until the order is `READY`. After that only an admin can cancel, with a `reason`. A paid order is then marked for a refund.""")
	@Refusals({
			"404 ORDER_NOT_FOUND: no such order, or it is not yours",
			"403 FORBIDDEN: your role cannot set this status",
			"409 PAYMENT_REQUIRED: the order must be paid before it is accepted",
			"409 ILLEGAL_TRANSITION: the order cannot go from its status to this one",
			"409 NO_RIDER_ASSIGNED: no rider has accepted the order yet",
			"409 OTP_REQUIRED: this order is delivered with the customer's code",
			"409 CANCELLATION_CLOSED: the food is ready, only an admin can cancel now" })
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
			@ExampleObject(name = "Restaurant: accept", value = """
			{ "status": "ACCEPTED" }"""),
			@ExampleObject(name = "Restaurant: food is ready", value = """
			{ "status": "READY" }"""),
			@ExampleObject(name = "Rider: picked up", value = """
			{ "status": "PICKED_UP" }"""),
			@ExampleObject(name = "Rider: delivered (way A only)", value = """
			{ "status": "DELIVERED" }"""),
			@ExampleObject(name = "Customer or restaurant: cancel", value = """
			{ "status": "CANCELLED" }""") }))
	@PostMapping("/{id}/status")
	OrderView move(CurrentUser user, @PathVariable UUID id, @Valid @RequestBody StatusRequest request) {
		return transitions.move(user, id, request.status(), request.reason());
	}

}
