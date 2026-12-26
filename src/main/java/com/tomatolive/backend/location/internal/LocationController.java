package com.tomatolive.backend.location.internal;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.tomatolive.backend.location.LocationBuffer;
import com.tomatolive.backend.location.Ping;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.ApiGroups;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.GeoPoint;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Receives rider pings, normally one every 5 seconds. */
@RestController
@RequiredArgsConstructor
class LocationController {

	/** Unix times above this are milliseconds: as seconds they would be after the year 5000. */
	private static final long SMALLEST_MILLIS = 100_000_000_000L;

	private final LocationBuffer buffer;
	private final LocationProperties properties;
	private final Clock clock;

	/** @param timestamp ISO text, or unix time in seconds or milliseconds. Left out, it means now. */
	record PingRequest(
			@NotNull @DecimalMin("-90") @DecimalMax("90") @JsonAlias("latitude") Double lat,
			@NotNull @DecimalMin("-180") @DecimalMax("180") @JsonAlias({ "lon", "longitude" }) Double lng,
			@JsonAlias({ "ts", "recorded_at" }) String timestamp) {
	}

	record PingReceipt(boolean accepted) {
	}

	/** Answers before the position is saved: it is written with the next batch. */
	@Operation(operationId = "reportPosition", summary = "Send the position of the rider", tags = ApiGroups.RIDER, description = """
			Riders send this every 5 seconds. After 60 seconds of silence they count as offline and get no offers.

			`timestamp` can be left out. `id` is the rider's own id.""")
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
			@ExampleObject(name = "Near the restaurant", value = """
			{ "lat": 12.972, "lng": 77.595 }""") }))
	@PostMapping("/api/riders/{id}/location")
	@ResponseStatus(HttpStatus.ACCEPTED)
	@PreAuthorize("hasRole('RIDER')")
	PingReceipt receive(CurrentUser user, @PathVariable UUID id, @Valid @RequestBody PingRequest request) {
		if (!user.id().equals(id)) {
			throw ApiException.forbidden("You can only report your own position.");
		}
		if (request.lat().isNaN() || request.lng().isNaN()) {
			throw ApiException.invalid("lat", "must be a number");
		}
		buffer.add(new Ping(id, new GeoPoint(request.lat(), request.lng()), timeOf(request.timestamp())));
		return new PingReceipt(true);
	}

	private Instant timeOf(String timestamp) {
		Instant now = clock.instant();
		if (timestamp == null) {
			return now;
		}
		Instant time = parse(timestamp);
		if (time.isAfter(now.plus(properties.maxClockLead())) || time.isBefore(now.minus(properties.maxPingAge()))) {
			throw ApiException.invalid("timestamp", "must be recent and not in the future");
		}
		return time;
	}

	private static Instant parse(String timestamp) {
		try {
			if (timestamp.matches("\\d{1,15}")) {
				long number = Long.parseLong(timestamp);
				return number >= SMALLEST_MILLIS ? Instant.ofEpochMilli(number) : Instant.ofEpochSecond(number);
			}
			return OffsetDateTime.parse(timestamp).toInstant();
		}
		catch (DateTimeException e) {
			throw ApiException.invalid("timestamp", "must be ISO 8601 text or unix time");
		}
	}

}
