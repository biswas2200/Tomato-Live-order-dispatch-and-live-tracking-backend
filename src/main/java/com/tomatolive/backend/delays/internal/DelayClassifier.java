package com.tomatolive.backend.delays.internal;

import com.tomatolive.backend.delays.DelayLabel;
import com.tomatolive.backend.delays.DelayReasons;
import com.tomatolive.backend.orders.OrderDelays;
import com.tomatolive.backend.orders.OrderEvents.OrderClosed;
import com.tomatolive.backend.orders.OrderEvents.OrderPickedUp;
import com.tomatolive.backend.orders.OrderLookup;
import com.tomatolive.backend.orders.OrderView;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Finds the reason with fixed rules, and saves it for the operations team when an order is picked up or closed. */
@Component
@RequiredArgsConstructor
class DelayClassifier implements DelayReasons {

	private final List<DelayRule> rules;
	private final OrderLookup orders;
	private final OrderDelays delays;

	@Override
	public Optional<DelayLabel> of(OrderView order) {
		return rules.stream().filter(rule -> rule.matches(order)).map(DelayRule::label).findFirst();
	}

	@EventListener
	void on(OrderPickedUp event) {
		save(event.orderId());
	}

	@EventListener
	void on(OrderClosed event) {
		save(event.orderId());
	}

	private void save(UUID orderId) {
		orders.find(orderId).flatMap(this::of).ifPresent(label -> delays.label(orderId, label.name()));
	}

}
