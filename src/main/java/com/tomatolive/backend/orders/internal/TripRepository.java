package com.tomatolive.backend.orders.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface TripRepository extends Repository<CustomerOrder, UUID> {

	@Query(value = """
			SELECT o.id AS orderId, o.rider_id AS riderId, ST_Y(CAST(o.dropoff_point AS geometry)) AS lat,
			       ST_X(CAST(o.dropoff_point AS geometry)) AS lng
			FROM orders o
			WHERE o.outlet_id = :outletId AND o.status = 'READY' AND o.rider_id IS NOT NULL
			  AND o.dropoff_point IS NOT NULL
			  AND NOT EXISTS (SELECT 1 FROM orders other WHERE other.rider_id = o.rider_id AND other.id <> o.id
			                  AND other.status IN ('READY', 'PICKED_UP'))
			""", nativeQuery = true)
	List<WaitingPickup> findPickups(UUID outletId);

	/** Always in the same sequence, so that two requests cannot block each other. */
	@Query(value = """
			SELECT id FROM orders WHERE rider_id = :riderId AND status = 'READY' AND id <> :except
			ORDER BY id FOR NO KEY UPDATE
			""", nativeQuery = true)
	List<UUID> lockPickupsOf(UUID riderId, UUID except);

	@Query(value = """
			SELECT o.id AS orderId, o.rider_id AS riderId, ST_Y(CAST(o.dropoff_point AS geometry)) AS lat,
			       ST_X(CAST(o.dropoff_point AS geometry)) AS lng
			FROM orders o
			WHERE o.rider_id = :riderId AND o.id <> :except AND o.outlet_id = :outletId AND o.status = 'READY'
			  AND o.dropoff_point IS NOT NULL
			  AND NOT EXISTS (SELECT 1 FROM orders other WHERE other.rider_id = :riderId AND other.id <> o.id
			                  AND other.id <> :except AND other.status IN ('READY', 'PICKED_UP'))
			""", nativeQuery = true)
	Optional<WaitingPickup> findOnlyOther(UUID riderId, UUID except, UUID outletId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			UPDATE orders SET trip_id = :tripId, trip_stop = CASE WHEN id = :first THEN 1 ELSE 2 END
			WHERE id IN (:first, :second)
			""", nativeQuery = true)
	void save(UUID tripId, UUID first, UUID second);

	@Query("SELECT o FROM CustomerOrder o WHERE o.tripId = :tripId AND o.tripStop = 1 AND o.status IN (READY, PICKED_UP)")
	Optional<CustomerOrder> findOpenFirstStop(UUID tripId);

	interface WaitingPickup {

		UUID getOrderId();

		UUID getRiderId();

		double getLat();

		double getLng();

	}

}
