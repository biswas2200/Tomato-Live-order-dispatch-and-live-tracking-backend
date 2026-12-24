package com.tomatolive.backend.orders.internal;

import com.tomatolive.backend.orders.OrderLookup;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.PaymentStatus;
import com.tomatolive.backend.outlets.OutletDirectory;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.GeoPoint;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates orders and reads them for the people involved. */
@Service
@RequiredArgsConstructor
@Transactional
class OrderService implements OrderLookup {

	private static final int LONGEST_KEY = 200;

	private final OrderRepository orders;
	private final OutletDirectory outlets;

	/** The order, and whether this request created it. */
	record CreateResult(OrderView order, boolean created) {
	}

	/** Creates an order once per customer and key. A repeat returns the first order, and a different order is refused. */
	public CreateResult create(CurrentUser customer, String key, CreateOrderRequest request) {
		if (key.isBlank() || key.length() > LONGEST_KEY) {
			throw ApiException.invalid("Idempotency-Key", "must have 1 to " + LONGEST_KEY + " characters");
		}
		BigDecimal total = request.payable();
		UUID outletId = outlets.get(request.restaurantId()).id();
		GeoPoint dropoff = request.dropoff();
		boolean created = insert(customer, key, outletId, total, dropoff);
		CustomerOrder order = orders.findByCustomerIdAndIdempotencyKey(customer.id(), key).orElseThrow();
		if (created) {
			order.getLines().addAll(request.lines());
		}
		else if (!order.isSameAs(outletId, total, dropoff, request.lines())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "IDEMPOTENCY_KEY_REUSED",
					"This Idempotency-Key was already used for a different order.");
		}
		return new CreateResult(order.toView(), created);
	}

	private boolean insert(CurrentUser customer, String key, UUID outletId, BigDecimal total, GeoPoint dropoff) {
		try {
			return orders.insertUnlessKeyUsed(UUID.randomUUID(), customer.id(), outletId, total, key, customer.eval(),
					dropoff == null ? null : dropoff.lat(), dropoff == null ? null : dropoff.lng()) == 1;
		}
		catch (DataIntegrityViolationException e) {
			// The outlet was just read, so it is the customer who no longer exists.
			throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "This account no longer exists.");
		}
	}

	@Override
	@Transactional(readOnly = true)
	public OrderView get(CurrentUser user, UUID orderId) {
		return orders.findById(orderId).filter(order -> maySee(user, order)).map(CustomerOrder::toView)
				.orElseThrow(OrderService::notFound);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<OrderView> find(UUID orderId) {
		return orders.findById(orderId).map(CustomerOrder::toView);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<OrderView> latestOf(UUID customerId) {
		return orders.findFirstByCustomerIdOrderByCreatedAtDesc(customerId).map(CustomerOrder::toView);
	}

	static ApiException notFound() {
		return ApiException.notFound("ORDER_NOT_FOUND", "No such order.");
	}

	static boolean maySee(CurrentUser user, CustomerOrder order) {
		return switch (user.role()) {
			case ADMIN -> true;
			case CUSTOMER -> user.id().equals(order.getCustomerId());
			case RIDER -> user.id().equals(order.getRiderId());
			case OUTLET_STAFF -> user.staffOf(order.getOutletId()) && (order.getPaymentStatus() == PaymentStatus.PAID
					|| order.getPaymentStatus() == PaymentStatus.REFUND_PENDING);
		};
	}

}
