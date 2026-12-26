package com.tomatolive.backend.tracking.internal;

import com.tomatolive.backend.shared.ApiGroups;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Refusals;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** The live view of an order, as Server-Sent Events: status, position, eta and handover_otp. */
@RestController
@RequiredArgsConstructor
class TrackingController {

	private final TrackingStreams streams;

	@Operation(operationId = "trackOrder", summary = "Watch an order live", tags = ApiGroups.WATCH, description = """
			A stream of Server-Sent Events that stays open until the order is finished. This page shows nothing until then, so use a terminal:

			```bash
			curl -N https://tomato-live-b1va.onrender.com/api/orders/paste-the-order-id/track -H 'Authorization: Bearer paste-the-customer-token'
			```

			- `status`: at the start and after every change
			- `position`: where the rider is
			- `eta`: seconds until arrival
			- `handover_otp`: the delivery code, for the customer only

			For the customer, the rider and the restaurant of the order, and an admin.""")
	@ApiResponse(responseCode = "200", description = "The stream", content = @Content(mediaType = "text/event-stream",
			schema = @Schema(type = "string"), examples = @ExampleObject("event:eta\ndata:{\"seconds\":420,\"arrives_at\":\"2026-01-01T12:07:00Z\"}")))
	@Refusals({
			"404 ORDER_NOT_FOUND: no such order, or it is not yours" })
	@GetMapping(path = "/api/orders/{id}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	ResponseEntity<SseEmitter> track(CurrentUser user, @PathVariable UUID id) {
		return ResponseEntity.ok()
				.cacheControl(CacheControl.noStore())
				// Tells proxies such as nginx to pass events on at once.
				.header("X-Accel-Buffering", "no")
				.body(streams.subscribe(user, id));
	}

}
