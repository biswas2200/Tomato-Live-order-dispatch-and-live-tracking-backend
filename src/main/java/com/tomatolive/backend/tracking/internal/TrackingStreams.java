package com.tomatolive.backend.tracking.internal;

import com.tomatolive.backend.handover.OtpIssued;
import com.tomatolive.backend.location.PositionsUpdated;
import com.tomatolive.backend.location.RiderPosition;
import com.tomatolive.backend.location.RiderPositions;
import com.tomatolive.backend.orders.OrderEvents.OrderStatusChanged;
import com.tomatolive.backend.orders.OrderLookup;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.SharedTrips;
import com.tomatolive.backend.outlets.OutletDirectory;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.Role;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Pushes order and rider changes to everybody watching an order. The work happens
 * on threads of its own, after the change is committed, never inside the request
 * that caused it. Streams live in this instance only.
 */
@Component
@RequiredArgsConstructor
class TrackingStreams {

	private final OrderLookup orders;
	private final OutletDirectory outlets;
	private final RiderPositions positions;
	private final SharedTrips trips;
	private final EtaCalculator eta;
	private final TrackingProperties properties;
	private final Clock clock;

	private final ConcurrentMap<UUID, TrackedOrder> tracked = new ConcurrentHashMap<>();
	private final ExecutorService statusWork = Executors.newVirtualThreadPerTaskExecutor();
	/** One thread, so positions arrive in order. */
	private final ExecutorService positionWork = Executors
			.newSingleThreadExecutor(Thread.ofVirtual().name("tracking-positions").factory());

	/** Opens a stream for a person involved in the order. It starts with the current state. */
	SseEmitter subscribe(CurrentUser user, UUID orderId) {
		orders.get(user, orderId);
		SseEmitter emitter = new SseEmitter(properties.longestStream().toMillis());
		Subscriber[] self = new Subscriber[1];
		self[0] = new Subscriber(emitter, user.role() == Role.CUSTOMER, properties.heartbeat(),
				() -> remove(orderId, self[0]));
		TrackedOrder target = tracked.compute(orderId, (id, existing) -> {
			TrackedOrder order = existing == null ? new TrackedOrder() : existing;
			order.subscribers.add(self[0]);
			return order;
		});
		pushState(orderId, target, List.of(self[0]));
		self[0].start();
		return emitter;
	}

	int openStreams() {
		return tracked.values().stream().mapToInt(order -> order.subscribers.size()).sum();
	}

	@TransactionalEventListener
	void on(OrderStatusChanged event) {
		TrackedOrder target = tracked.get(event.orderId());
		if (target != null) {
			statusWork.execute(() -> pushState(event.orderId(), target, target.subscribers));
		}
		// The next customer on the same trip gets a new arrival time.
		tracked.forEach((id, next) -> {
			OrderView before = next.stopBefore;
			if (before != null && before.id().equals(event.orderId())) {
				statusWork.execute(() -> pushState(id, next, next.subscribers));
			}
		});
	}

	@TransactionalEventListener
	void on(OtpIssued event) {
		TrackedOrder target = tracked.get(event.orderId());
		if (target != null) {
			target.subscribers.stream().filter(Subscriber::isCustomer)
					.forEach(subscriber -> subscriber.send(TrackingMessage.otp(event.code())));
		}
	}

	@EventListener
	void on(PositionsUpdated event) {
		if (!tracked.isEmpty()) {
			positionWork.execute(() -> pushPositions(event.positions()));
		}
	}

	/** Ends all streams first, because the web server waits for open requests when it stops. */
	@EventListener(ContextClosedEvent.class)
	void endAll() {
		tracked.values().forEach(order -> order.subscribers.forEach(Subscriber::end));
	}

	@PreDestroy
	void stopWork() {
		statusWork.shutdown();
		positionWork.shutdown();
	}

	/** Reads the order again and sends what is true now, then closes the streams of a finished order. */
	private void pushState(UUID orderId, TrackedOrder target, List<Subscriber> receivers) {
		target.lock.lock();
		try {
			OrderView order = orders.find(orderId).orElseThrow();
			if (target.outlet == null) {
				target.outlet = outlets.get(order.restaurantId()).location();
			}
			target.stopBefore = trips.openStopBefore(order).orElse(null);
			target.order = order;
			receivers.forEach(receiver -> receiver.send(TrackingMessage.status(order)));
			if (order.status().isFinal()) {
				receivers.forEach(Subscriber::end);
			}
			else if (order.riderId() != null) {
				positions.find(order.riderId()).ifPresent(rider -> pushPosition(target, rider, receivers));
			}
		}
		finally {
			target.lock.unlock();
		}
	}

	private void pushPositions(List<RiderPosition> updated) {
		Map<UUID, RiderPosition> byRider = updated.stream()
				.collect(Collectors.toMap(RiderPosition::riderId, Function.identity()));
		tracked.values().forEach(target -> {
			OrderView order = target.order;
			RiderPosition rider = order == null || order.riderId() == null ? null : byRider.get(order.riderId());
			if (rider != null && !order.status().isFinal()) {
				pushPosition(target, rider, target.subscribers);
			}
		});
	}

	private void pushPosition(TrackedOrder target, RiderPosition rider, List<Subscriber> receivers) {
		receivers.forEach(receiver -> receiver.send(TrackingMessage.position(rider)));
		eta.estimate(target.order.status(), rider.position(), rider.speedMps(), target.outlet, target.order.dropoff(),
				target.stopBefore)
				.ifPresent(left -> receivers
						.forEach(receiver -> receiver.send(TrackingMessage.eta(left, clock.instant()))));
	}

	private void remove(UUID orderId, Subscriber subscriber) {
		tracked.computeIfPresent(orderId, (id, order) -> {
			order.subscribers.remove(subscriber);
			return order.subscribers.isEmpty() ? null : order;
		});
	}

}
