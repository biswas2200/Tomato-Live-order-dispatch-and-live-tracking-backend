package com.tomatolive.backend.dispatch.internal;

import com.tomatolive.backend.dispatch.internal.DispatchEvents.JobQueued;
import com.tomatolive.backend.orders.OrderEvents.OrderReady;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Puts orders in the dispatch queue, always inside the transaction that made it necessary. */
@Component
@RequiredArgsConstructor
class DispatchQueue {

	private final DispatchJobRepository jobs;
	private final DispatchProperties properties;
	private final ApplicationEventPublisher events;

	/** Runs in the same transaction as the READY change: both are saved, or neither. */
	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void on(OrderReady event) {
		add(event.orderId());
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void add(UUID orderId) {
		jobs.enqueue(orderId, properties.firstRadiusMetres());
		events.publishEvent(new JobQueued());
	}

}
