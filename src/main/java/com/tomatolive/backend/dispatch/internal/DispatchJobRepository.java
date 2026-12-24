package com.tomatolive.backend.dispatch.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** The dispatch queue. A row is claimed by locking it, so a crashed worker's job is free again at once. */
interface DispatchJobRepository extends JpaRepository<DispatchJob, Long> {

	/** Queues the order, unless it is queued already. A repeated search starts as wide as the last one. */
	@Modifying
	@Query(value = """
			INSERT INTO dispatch_jobs (order_id, radius_m)
			VALUES (:orderId, COALESCE((SELECT max(radius_m) FROM dispatch_jobs WHERE order_id = :orderId), :firstRadius))
			ON CONFLICT (order_id) WHERE status = 'PENDING' DO NOTHING
			""", nativeQuery = true)
	void enqueue(UUID orderId, int firstRadius);

	@Query(value = "SELECT EXISTS (SELECT 1 FROM dispatch_jobs WHERE status = 'PENDING' AND run_at <= now())",
			nativeQuery = true)
	boolean isAnyDue();

	/** Also counts jobs that wait for their next try. */
	@Query(value = "SELECT EXISTS (SELECT 1 FROM dispatch_jobs WHERE status = 'PENDING')", nativeQuery = true)
	boolean isAnyPending();

	/** Takes the oldest due job that no other worker holds. */
	@Query(value = """
			SELECT * FROM dispatch_jobs WHERE status = 'PENDING' AND run_at <= now()
			ORDER BY run_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
			""", nativeQuery = true)
	Optional<DispatchJob> claimNext();

	@Modifying
	@Query(value = "UPDATE dispatch_jobs SET status = 'DONE' WHERE id = :id", nativeQuery = true)
	void finish(long id);

	@Modifying
	@Query(value = """
			UPDATE dispatch_jobs SET radius_m = :radius, run_at = now() + make_interval(secs => :waitSeconds)
			WHERE id = :id
			""", nativeQuery = true)
	void retryLater(long id, int radius, double waitSeconds);

}
