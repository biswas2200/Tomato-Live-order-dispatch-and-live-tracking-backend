package com.tomatolive.backend.orders.internal;

import com.tomatolive.backend.orders.OrderEvents.OrderClosed;
import com.tomatolive.backend.orders.OrderEvents.OrderStatusChanged;
import com.tomatolive.backend.orders.OrderPayments;
import com.tomatolive.backend.shared.ApiException;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
@Transactional
class OrderPaymentUpdater implements OrderPayments {

	private final OrderRepository orders;
	private final ApplicationEventPublisher events;

	@Override
	public void markPaid(UUID orderId, BigDecimal amount) {
		CustomerOrder order = orders.findById(orderId).orElseThrow(OrderService::notFound);
		if (order.getTotalAmount().compareTo(amount) != 0) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "AMOUNT_MISMATCH",
					"The paid amount differs from the order's total.");
		}
		if (orders.markPaid(orderId) == 1) {
			events.publishEvent(new OrderStatusChanged(orderId));
		}
	}

	@Override
	public void markFailed(UUID orderId) {
		orders.findById(orderId).orElseThrow(OrderService::notFound);
		if (orders.markPaymentFailed(orderId) == 1) {
			events.publishEvent(new OrderClosed(orderId, null));
			events.publishEvent(new OrderStatusChanged(orderId));
		}
	}

}
