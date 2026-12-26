package com.tomatolive.backend.orders.internal;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface OrderRepository extends JpaRepository<CustomerOrder, UUID> {

	Optional<CustomerOrder> findByCustomerIdAndIdempotencyKey(UUID customerId, String idempotencyKey);

	Optional<CustomerOrder> findFirstByCustomerIdOrderByCreatedAtDesc(UUID customerId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("UPDATE CustomerOrder o SET o.delayLabel = :label WHERE o.id = :id")
	void setDelayLabel(UUID id, String label);

	/** Inserts the order, or changes nothing when this customer already used the key. */
	@Modifying
	@Query(value = """
			INSERT INTO orders (id, customer_id, outlet_id, total_amount, idempotency_key, eval, dropoff_point)
			VALUES (:id, :customerId, :outletId, :total, :key, :eval,
			        CAST(ST_SetSRID(ST_MakePoint(CAST(:lng AS double precision), CAST(:lat AS double precision)), 4326)
			             AS geography))
			ON CONFLICT (customer_id, idempotency_key) DO NOTHING
			""", nativeQuery = true)
	int insertUnlessKeyUsed(UUID id, UUID customerId, UUID outletId, BigDecimal total, String key, boolean eval,
			Double lat, Double lng);

	/**
	 * Moves the order only if it is still in the expected state. Records the time
	 * of the move, and asks for a refund when a paid order is cancelled.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			UPDATE orders SET
			    status         = :to,
			    accepted_at    = CASE WHEN :to = 'ACCEPTED' THEN now() ELSE accepted_at END,
			    ready_at       = CASE WHEN :to = 'READY' THEN now() ELSE ready_at END,
			    picked_up_at   = CASE WHEN :to = 'PICKED_UP' THEN now() ELSE picked_up_at END,
			    delivered_at   = CASE WHEN :to = 'DELIVERED' THEN now() ELSE delivered_at END,
			    cancelled_at   = CASE WHEN :to = 'CANCELLED' THEN now() ELSE cancelled_at END,
			    cancel_reason  = CASE WHEN :to = 'CANCELLED' THEN CAST(:reason AS text) ELSE cancel_reason END,
			    payment_status = CASE WHEN :to = 'CANCELLED' AND payment_status = 'PAID' THEN 'REFUND_PENDING'
			                          ELSE payment_status END
			WHERE id = :id AND status = :from
			""", nativeQuery = true)
	int move(UUID id, String from, String to, String reason);

	/** Sets the rider only if the order is ready and nobody has it. This is what prevents a double assignment. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("UPDATE CustomerOrder o SET o.riderId = :riderId WHERE o.id = :id AND o.riderId IS NULL AND o.status = READY")
	int assignRider(UUID id, UUID riderId);

	/** Cancels a ready order that still has no rider. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			UPDATE orders SET status = 'CANCELLED', cancelled_at = now(), cancel_reason = :reason,
			    payment_status = CASE WHEN payment_status = 'PAID' THEN 'REFUND_PENDING' ELSE payment_status END
			WHERE id = :id AND status = 'READY' AND rider_id IS NULL
			""", nativeQuery = true)
	int cancelWithoutRider(UUID id, String reason);

	/** One statement decides between "paid" and "refund", so a cancellation at the same moment is safe. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			UPDATE orders SET payment_status = CASE WHEN status = 'CANCELLED' THEN 'REFUND_PENDING' ELSE 'PAID' END
			WHERE id = :id AND payment_status IN ('PENDING', 'FAILED')
			""", nativeQuery = true)
	int markPaid(UUID id);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			UPDATE orders SET payment_status = 'FAILED', status = 'CANCELLED', cancelled_at = now(),
			    cancel_reason = 'payment failed'
			WHERE id = :id AND payment_status = 'PENDING' AND status = 'PLACED'
			""", nativeQuery = true)
	int markPaymentFailed(UUID id);

	/** Locks the row if the order is ready and has no rider. */
	@Query(value = """
			SELECT outlet_id AS outletId, CAST(EXTRACT(EPOCH FROM now() - ready_at) AS float8) AS waitingSeconds,
			       ST_Y(CAST(dropoff_point AS geometry)) AS lat, ST_X(CAST(dropoff_point AS geometry)) AS lng
			FROM orders WHERE id = :id AND status = 'READY' AND rider_id IS NULL
			FOR NO KEY UPDATE
			""", nativeQuery = true)
	Optional<WaitingOrder> lockWithoutRider(UUID id);

	interface WaitingOrder {

		UUID getOutletId();

		double getWaitingSeconds();

		Double getLat();

		Double getLng();

	}

}
