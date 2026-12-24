package com.tomatolive.backend.dispatch.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Offers. All deadlines are set and checked by the database clock. */
interface OfferRepository extends JpaRepository<Offer, UUID> {

	@Modifying
	@Query(value = """
			INSERT INTO offers (id, order_id, rider_id, expires_at)
			VALUES (:id, :orderId, :riderId, clock_timestamp() + make_interval(secs => :windowSeconds))
			""", nativeQuery = true)
	void open(UUID id, UUID orderId, UUID riderId, double windowSeconds);

	@Query("SELECT count(o) FROM Offer o WHERE o.riderId = :riderId AND o.status = OFFERED")
	int countLive(UUID riderId);

	@Query("SELECT count(o) > 0 FROM Offer o WHERE o.orderId = :orderId AND o.status = OFFERED")
	boolean hasLive(UUID orderId);

	@Query("SELECT count(o) FROM Offer o WHERE o.orderId = :orderId AND o.status IN (EXPIRED, DECLINED)")
	int countMissed(UUID orderId);

	/** Closes every overdue offer and returns the orders that need another rider. */
	@Query(value = """
			UPDATE offers SET status = 'EXPIRED'
			WHERE status = 'OFFERED' AND expires_at <= clock_timestamp()
			RETURNING order_id
			""", nativeQuery = true)
	List<UUID> expireDue();

	@Query(value = """
			SELECT CAST(EXTRACT(EPOCH FROM min(expires_at) - clock_timestamp()) AS float8)
			FROM offers WHERE status = 'OFFERED'
			""", nativeQuery = true)
	Optional<Double> secondsUntilNextDeadline();

	/** Closes a live offer with the rider's answer. Returns 0 when it is too late. */
	@Modifying(clearAutomatically = true)
	@Query(value = """
			UPDATE offers SET status = :answer
			WHERE id = :id AND status = 'OFFERED' AND expires_at > clock_timestamp()
			""", nativeQuery = true)
	int answer(UUID id, String answer);

	@Modifying
	@Query("UPDATE Offer o SET o.status = WITHDRAWN WHERE o.orderId = :orderId AND o.status = OFFERED")
	void withdraw(UUID orderId);

	@Query(value = """
			SELECT * FROM offers WHERE rider_id = :riderId AND status = 'OFFERED' AND expires_at > clock_timestamp()
			ORDER BY created_at
			""", nativeQuery = true)
	List<Offer> findLive(UUID riderId);

}
