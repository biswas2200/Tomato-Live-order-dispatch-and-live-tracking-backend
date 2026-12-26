package com.tomatolive.backend.support.internal;

import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.PaymentStatus;
import com.tomatolive.backend.support.OrderFacts;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/** The questions and sentences in support-eval/cases.json. */
record EvalCases(Map<String, Order> orders, List<Case> cases, List<Sentence> sentences) {

	/** @param says words a true answer about this order contains. @param never words that are false for it */
	record Order(OrderStatus status, PaymentStatus payment, Boolean rider, String says, String never) {
	}

	/**
	 * @param tools  the tools needed for a good answer, empty when any or none is fine
	 * @param status false when the answer need not mention the status of the order
	 */
	record Case(String id, String area, String order, Integer minutes, DelayLabel delay, String ask,
			List<String> tools, Boolean status, String says, String never) {

		boolean mustSayStatus() {
			// A question about the reason alone may be answered with the reason alone.
			return !Boolean.FALSE.equals(status) && tools.contains("get_order_status");
		}

	}

	/** One sentence whose truth we know. It tests the check in the application, without any call. */
	record Sentence(String order, Integer minutes, DelayLabel delay, String text, @JsonProperty("true") boolean isTrue) {
	}

	static EvalCases load() throws IOException {
		try (InputStream file = EvalCases.class.getResourceAsStream("/support-eval/cases.json")) {
			return JsonMapper.builder().build().readValue(file, EvalCases.class);
		}
	}

	OrderFacts facts(String orderName, Integer minutes, DelayLabel delay) {
		Order order = orders.get(orderName);
		if (order.status() == null) {
			return null;
		}
		return new OrderFacts(new OrderView(UUID.randomUUID(), order.status(), order.payment(), BigDecimal.TEN,
				UUID.randomUUID(), UUID.randomUUID(), Boolean.TRUE.equals(order.rider()) ? UUID.randomUUID() : null, List.of(), null, null,
				null, Instant.now(), null, null, null, null, null, null), minutes == null ? null : Duration.ofMinutes(minutes),
				delay);
	}

}
