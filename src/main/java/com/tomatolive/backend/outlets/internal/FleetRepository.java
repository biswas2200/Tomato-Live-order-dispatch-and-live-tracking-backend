package com.tomatolive.backend.outlets.internal;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface FleetRepository extends JpaRepository<Fleet, UUID> {

	@Query(value = "SELECT * FROM fleets WHERE eval ORDER BY created_at DESC LIMIT 1", nativeQuery = true)
	Optional<Fleet> findNewestEval();

}
