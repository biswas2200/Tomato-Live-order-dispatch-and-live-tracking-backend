package com.tomatolive.backend.orders.internal;

import com.tomatolive.backend.orders.OrderAssignment;
import com.tomatolive.backend.orders.OrderCancellation;
import com.tomatolive.backend.orders.OrderDelays;
import com.tomatolive.backend.orders.OrderDelivery;
import com.tomatolive.backend.orders.OrderEvents.OrderClosed;
import com.tomatolive.backend.orders.OrderEvents.OrderPickedUp;
import com.tomatolive.backend.orders.OrderEvents.OrderReady;
import com.tomatolive.backend.orders.OrderEvents.OrderStatusChanged;
import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.PaymentStatus;
import com.tomatolive.backend.orders.UnassignedOrders;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.GeoPoint;
import com.tomatolive.backend.shared.Role;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves orders through their states. Every move is one conditional update, so
 * when two requests race, exactly one wins and the other is refused.
 */
@Service
@RequiredArgsConstructor
@Transactional
class OrderTransitionService implements OrderAssignment, OrderCancellation, OrderDelays, OrderDelivery,
		UnassignedOrders {

	private final OrderRepository orders;
	private final ApplicationEventPublisher events;

	/** Moves an order on behalf of a person, after checking their role and the rules of the target state. */
	public OrderView move(CurrentUser user, UUID orderId, OrderStatus to, String reason) {
		CustomerOrder order = orders.findById(orderId).filter(found -> OrderService.maySee(user, found))
				.orElseThrow(OrderService::notFound);
		if (!OrderMoves.mayAskFor(user.role(), to)) {
			throw ApiException.forbidden("Your role cannot set this status.");
		}
		OrderStatus from = order.getStatus();
		if (!OrderMoves.isLegal(from, to)) {
			throw illegal(from, to);
		}
		switch (to) {
			case ACCEPTED -> requirePayment(order);
			case PICKED_UP -> requireRider(order);
			case DELIVERED -> requireTestOrder(order);
			case CANCELLED -> requireCancellationRights(user, from, reason);
			default -> {
				// READY has no rule beyond the state machine.
			}
		}
		return apply(orderId, from, to, reason);
	}

	@Override
	public boolean assign(UUID orderId, UUID riderId) {
		if (orders.assignRider(orderId, riderId) == 0) {
			return false;
		}
		events.publishEvent(new OrderStatusChanged(orderId));
		return true;
	}

	@Override
	public boolean cancelUnfulfilled(UUID orderId, String reason) {
		if (orders.cancelWithoutRider(orderId, reason) == 0) {
			return false;
		}
		events.publishEvent(new OrderClosed(orderId, null));
		events.publishEvent(new OrderStatusChanged(orderId));
		return true;
	}

	@Override
	public void confirm(UUID orderId, UUID riderId) {
		orders.findById(orderId).filter(order -> riderId.equals(order.getRiderId()))
				.orElseThrow(OrderService::notFound);
		apply(orderId, OrderStatus.PICKED_UP, OrderStatus.DELIVERED, null);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<UnassignedOrder> lock(UUID orderId) {
		return orders.lockWithoutRider(orderId).map(order -> new UnassignedOrder(orderId, order.getOutletId(),
				Duration.ofMillis((long) (order.getWaitingSeconds() * 1000)),
				order.getLat() == null ? null : new GeoPoint(order.getLat(), order.getLng())));
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void label(UUID orderId, String label) {
		orders.setDelayLabel(orderId, label);
	}

	private OrderView apply(UUID orderId, OrderStatus from, OrderStatus to, String reason) {
		if (orders.move(orderId, from.name(), to.name(), reason) == 0) {
			throw illegal(from, to);
		}
		// Read again: a rider may have been assigned between the first read and the update.
		CustomerOrder moved = orders.findById(orderId).orElseThrow();
		if (to == OrderStatus.READY) {
			events.publishEvent(new OrderReady(orderId));
		}
		if (to == OrderStatus.PICKED_UP) {
			events.publishEvent(new OrderPickedUp(orderId));
		}
		if (to.isFinal()) {
			events.publishEvent(new OrderClosed(orderId, moved.getRiderId()));
		}
		events.publishEvent(new OrderStatusChanged(orderId));
		return moved.toView();
	}

	private static void requirePayment(CustomerOrder order) {
		if (order.getPaymentStatus() != PaymentStatus.PAID) {
			throw ApiException.conflict("PAYMENT_REQUIRED", "The order is not paid yet.");
		}
	}

	private static void requireRider(CustomerOrder order) {
		if (order.getRiderId() == null) {
			throw ApiException.conflict("NO_RIDER_ASSIGNED", "No rider has accepted this order yet.");
		}
	}

	private static void requireTestOrder(CustomerOrder order) {
		if (!order.isEval()) {
			throw ApiException.conflict("OTP_REQUIRED",
					"Confirm the delivery with the customer's code at /api/orders/{id}/deliver.");
		}
	}

	private static void requireCancellationRights(CurrentUser user, OrderStatus from, String reason) {
		if (!OrderMoves.isPastFreeCancellation(from)) {
			return;
		}
		if (user.role() != Role.ADMIN) {
			throw ApiException.conflict("CANCELLATION_CLOSED", "The order is ready, so it can no longer be cancelled.");
		}
		if (reason == null || reason.isBlank()) {
			throw ApiException.invalid("reason", "is required to cancel an order that is ready");
		}
	}

	private static ApiException illegal(OrderStatus from, OrderStatus to) {
		return ApiException.conflict("ILLEGAL_TRANSITION", "An order cannot go from " + from + " to " + to + ".");
	}

}
