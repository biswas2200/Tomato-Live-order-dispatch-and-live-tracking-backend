package com.tomatolive.backend.orders.internal;

import com.tomatolive.backend.orders.OrderStatus;
import com.tomatolive.backend.orders.OrderView;
import com.tomatolive.backend.orders.PaymentStatus;
import com.tomatolive.backend.shared.GeoPoint;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.Getter;
import org.locationtech.jts.geom.Point;

/** A stored order. Its state changes only through the conditional updates in OrderRepository. */
@Entity
@Table(name = "orders")
@Getter
class CustomerOrder {

	private static final int STOPS_PER_TRIP = 2;

	@Id
	private UUID id;
	private UUID customerId;
	private UUID outletId;
	private UUID riderId;
	@Enumerated(EnumType.STRING)
	private OrderStatus status;
	@Enumerated(EnumType.STRING)
	private PaymentStatus paymentStatus;
	private BigDecimal totalAmount;
	private String idempotencyKey;
	private boolean eval;
	@Column(columnDefinition = "geography(Point, 4326)")
	private Point dropoffPoint;
	private String cancelReason;
	private String delayLabel;
	private Instant createdAt;
	private Instant acceptedAt;
	private Instant readyAt;
	private Instant pickedUpAt;
	private Instant deliveredAt;
	private Instant cancelledAt;
	private UUID tripId;
	private Short tripStop;

	@ElementCollection
	@CollectionTable(name = "order_items", joinColumns = @JoinColumn(name = "order_id"))
	@OrderColumn(name = "line")
	private List<OrderLine> lines = new ArrayList<>();

	/** True when a repeated request asks for exactly this order. */
	boolean isSameAs(UUID outlet, BigDecimal total, GeoPoint dropoff, List<OrderLine> items) {
		return outletId.equals(outlet) && totalAmount.compareTo(total) == 0
				&& Objects.equals(GeoPoint.from(dropoffPoint), dropoff) && lines.size() == items.size()
				&& IntStream.range(0, items.size()).allMatch(i -> lines.get(i).isSameAs(items.get(i)));
	}

	OrderView toView() {
		return new OrderView(id, status, paymentStatus, totalAmount, outletId, customerId, riderId,
				lines.stream().map(line -> new OrderView.Item(line.name(), line.price(), line.quantity())).toList(),
				GeoPoint.from(dropoffPoint), delayLabel, cancelReason, createdAt, acceptedAt, readyAt, pickedUpAt,
				deliveredAt, cancelledAt, tripId == null ? null : new OrderView.Trip(tripId, tripStop, STOPS_PER_TRIP));
	}

}
