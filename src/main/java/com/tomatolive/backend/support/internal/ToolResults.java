package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.support.OrderFacts;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;

/**
 * What each tool returns for one order, as JSON. This is all the model can learn
 * about the order, so two orders with equal results get equal answers.
 */
record ToolResults(String status, String delay) {

	private static final String STATUS_TOOL = "get_order_status";
	private static final String DELAY_TOOL = "get_delay_reason";

	/** The tools as the model sees them. They take no arguments, so it cannot ask about another order. */
	static final List<Object> DESCRIPTIONS = List.of(
			describe(STATUS_TOOL, "The current status, payment and arrival time of the customer's order"),
			describe(DELAY_TOOL, "Whether the customer's order is late, and the recorded reason"));

	static ToolResults of(OrderFacts facts, JsonMapper json) {
		if (facts == null) {
			String none = json.writeValueAsString(Map.of("meaning", "The customer has no orders yet."));
			return new ToolResults(none, none);
		}
		// Linked, because the order of the fields must always be the same.
		Map<String, Object> status = new LinkedHashMap<>();
		status.put("status", facts.order().status().name());
		status.put("meaning", TemplateAnswerer.status(facts.order()));
		status.put("payment", facts.order().paymentStatus().name());
		status.put("rider_assigned", facts.order().riderId() != null);
		status.put("arrives_in_minutes", facts.eta() == null ? "unknown" : TemplateAnswerer.minutes(facts.eta()));
		Map<String, Object> delay = new LinkedHashMap<>();
		delay.put("delay", facts.delay() == null ? "NONE_RECORDED" : facts.delay().name());
		delay.put("meaning", TemplateAnswerer.reason(facts.delay()));
		return new ToolResults(json.writeValueAsString(status), json.writeValueAsString(delay));
	}

	/** The result of a tool, or nothing when there is no such tool. */
	Optional<String> of(String tool) {
		return switch (tool) {
			case STATUS_TOOL -> Optional.of(status);
			case DELAY_TOOL -> Optional.of(delay);
			default -> Optional.empty();
		};
	}

	private static Map<String, Object> describe(String name, String description) {
		return Map.of("type", "function", "function", Map.of("name", name, "description", description, "parameters",
				Map.of("type", "object", "properties", Map.of())));
	}

}
