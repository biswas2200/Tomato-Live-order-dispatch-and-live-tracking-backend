package com.tomatolive.backend.dispatch.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface CandidateRepository extends Repository<Offer, UUID> {

	/**
	 * The nearest riders who may take the order, nearest first: same fleet, approved, seen lately,
	 * inside the radius, with room, and not offered this order before. Live offers
	 * count as if accepted, so a rider is not offered more than they can carry.
	 */
	String ELIGIBLE = """
			SELECT r.id
			FROM rider_locations l
			JOIN riders r ON r.id = l.rider_id
			WHERE r.fleet_id = :fleetId
			  AND r.approval_status = 'APPROVED'
			  AND l.last_seen_at > now() - make_interval(secs => :offlineAfter)
			  AND ST_DWithin(l.position, CAST(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geography), :radius)
			  AND r.active_count + (SELECT count(*) FROM offers live
			                        WHERE live.rider_id = r.id AND live.status = 'OFFERED') < r.capacity
			  AND NOT EXISTS (SELECT 1 FROM offers past WHERE past.order_id = :orderId AND past.rider_id = r.id)
			""";
	String NEAREST_RIDERS = ELIGIBLE + """
			ORDER BY l.position <-> CAST(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geography)
			LIMIT 20
			""";

	@Query(value = NEAREST_RIDERS, nativeQuery = true)
	List<UUID> findNearest(UUID orderId, UUID fleetId, double lat, double lng, int radius, double offlineAfter);

	/** The riders of the list who may take the order, by the same rules. */
	@Query(value = ELIGIBLE + " AND r.id = ANY(CAST(:riderIds AS uuid[]))", nativeQuery = true)
	List<UUID> findEligible(UUID orderId, UUID fleetId, double lat, double lng, int radius, double offlineAfter,
			UUID[] riderIds);

}
