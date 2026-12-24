package com.tomatolive.backend.orders.internal;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface OrderRepository extends JpaRepository<CustomerOrder, UUID> {

	Optional<CustomerOrder> findByCustomerIdAndIdempotencyKey(UUID customerId, String idempotencyKey);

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

}
