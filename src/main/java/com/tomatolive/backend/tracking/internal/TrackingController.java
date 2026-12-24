package com.tomatolive.backend.tracking.internal;

import com.tomatolive.backend.shared.CurrentUser;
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

	@GetMapping(path = "/api/orders/{id}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	ResponseEntity<SseEmitter> track(CurrentUser user, @PathVariable UUID id) {
		return ResponseEntity.ok()
				.cacheControl(CacheControl.noStore())
				// Tells proxies such as nginx to pass events on at once.
				.header("X-Accel-Buffering", "no")
				.body(streams.subscribe(user, id));
	}

}
