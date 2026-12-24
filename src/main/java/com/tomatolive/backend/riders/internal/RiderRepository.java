package com.tomatolive.backend.riders.internal;

import com.tomatolive.backend.riders.ApprovalStatus;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Every change is one conditional statement, so parallel requests cannot overwrite each other. */
interface RiderRepository extends JpaRepository<Rider, UUID> {

	@Modifying
	@Query("UPDATE Rider r SET r.approvalStatus = :decision WHERE r.id = :riderId AND r.outletId = :outletId")
	int decide(UUID riderId, UUID outletId, ApprovalStatus decision);

	@Modifying
	@Query("UPDATE Rider r SET r.activeCount = r.activeCount + 1 WHERE r.id = :riderId AND r.activeCount < r.capacity")
	int claimPlace(UUID riderId);

	@Modifying
	@Query("UPDATE Rider r SET r.activeCount = r.activeCount - 1 WHERE r.id = :riderId AND r.activeCount > 0")
	int releasePlace(UUID riderId);

	@Query(value = "SELECT capacity - active_count FROM riders WHERE id = :riderId FOR NO KEY UPDATE", nativeQuery = true)
	int lockFreePlaces(UUID riderId);

}
