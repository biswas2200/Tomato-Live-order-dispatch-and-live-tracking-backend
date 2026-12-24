package com.tomatolive.backend.payments.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface PaymentEventRepository extends JpaRepository<PaymentEvent, String> {

	/** Returns 0 when the event was stored before, which means this one is a replay. */
	@Modifying
	@Query(value = """
			INSERT INTO payment_events (event_id, event_type, order_id) VALUES (:id, :type, :orderId)
			ON CONFLICT (event_id) DO NOTHING
			""", nativeQuery = true)
	int insertIfNew(String id, String type, UUID orderId);

}
