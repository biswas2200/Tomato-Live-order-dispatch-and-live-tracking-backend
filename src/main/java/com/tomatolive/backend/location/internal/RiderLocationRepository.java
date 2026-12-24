package com.tomatolive.backend.location.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface RiderLocationRepository extends JpaRepository<RiderLocation, UUID> {

	/**
	 * Saves a whole batch in one statement. Older pings and unknown riders change nothing.
	 * The speed blends 30% of the newest movement into the old estimate. It becomes
	 * unknown after a silence of over 60 seconds, and is never above 40 m/s, so a
	 * GPS jump cannot spoil the ETA.
	 */
	@Transactional
	@Query(value = """
			INSERT INTO rider_locations AS old (rider_id, position, recorded_at, last_seen_at)
			SELECT r.id, CAST(ST_SetSRID(ST_MakePoint(p.lng, p.lat), 4326) AS geography), p.recorded_at, now()
			FROM unnest(CAST(:riderIds AS uuid[]), CAST(:lats AS float8[]), CAST(:lngs AS float8[]),
			            CAST(:times AS timestamptz[])) WITH ORDINALITY AS p (rider_id, lat, lng, recorded_at, n)
			JOIN riders r ON r.id = p.rider_id
			ORDER BY p.n
			ON CONFLICT (rider_id) DO UPDATE SET
			    position     = EXCLUDED.position,
			    recorded_at  = EXCLUDED.recorded_at,
			    last_seen_at = EXCLUDED.last_seen_at,
			    speed_mps    = CASE
			        WHEN EXCLUDED.recorded_at - old.recorded_at > interval '60 seconds' THEN NULL
			        WHEN EXCLUDED.recorded_at - old.recorded_at < interval '1 second' THEN old.speed_mps
			        ELSE (SELECT CASE WHEN old.speed_mps IS NULL THEN moved.speed
			                          ELSE 0.7 * old.speed_mps + 0.3 * moved.speed END
			              FROM (SELECT LEAST(40, ST_Distance(old.position, EXCLUDED.position)
			                        / EXTRACT(EPOCH FROM EXCLUDED.recorded_at - old.recorded_at)) AS speed) moved)
			        END
			WHERE old.recorded_at <= EXCLUDED.recorded_at
			RETURNING *
			""", nativeQuery = true)
	List<RiderLocation> upsertAll(UUID[] riderIds, Double[] lats, Double[] lngs, Instant[] times);

	/** Marks riders online. The old recording time makes any real ping newer, and leaves the speed unknown. */
	@Transactional
	@Modifying
	@Query(value = """
			INSERT INTO rider_locations (rider_id, position, recorded_at, last_seen_at)
			SELECT id, CAST(ST_SetSRID(ST_MakePoint(:lng, :lat), 4326) AS geography), now() - interval '1 hour', now()
			FROM riders WHERE id IN (:riderIds)
			ON CONFLICT (rider_id) DO NOTHING
			""", nativeQuery = true)
	void placeOnline(List<UUID> riderIds, double lat, double lng);

}
