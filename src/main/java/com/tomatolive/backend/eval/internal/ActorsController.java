package com.tomatolive.backend.eval.internal;

import com.tomatolive.backend.shared.GeoPoint;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Creates ready-to-use test people. It exists only when EVAL_ENABLED is true. */
@RestController
@ConditionalOnProperty("eval.enabled")
@RequiredArgsConstructor
class ActorsController {

	private static final int MOST_PER_CALL = 20_000;

	private final ActorsCreator creator;

	record ActorsRequest(
			@Min(0) @Max(MOST_PER_CALL) Integer riders,
			@Min(0) @Max(MOST_PER_CALL) Integer restaurants,
			@Min(0) @Max(MOST_PER_CALL) Integer customers,
			@NotNull @Valid GeoPoint near,
			@Min(1) @Max(100) Integer riderCapacity) {

		/** Anything left out means none, and a capacity of 2. */
		ActorsRequest {
			riders = riders == null ? 0 : riders;
			restaurants = restaurants == null ? 0 : restaurants;
			customers = customers == null ? 0 : customers;
			riderCapacity = riderCapacity == null ? 2 : riderCapacity;
		}

	}

	record RiderActor(UUID id, String token, int capacity) {
	}

	record Actor(UUID id, String token) {
	}

	record Actors(List<RiderActor> riders, List<Actor> restaurants, List<Actor> customers) {
	}

	@PostMapping("/api/eval/actors")
	Actors create(@Valid @RequestBody ActorsRequest request) {
		return creator.create(request);
	}

}
