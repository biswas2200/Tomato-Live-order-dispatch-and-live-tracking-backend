package com.tomatolive.backend.riders.internal;

import com.tomatolive.backend.riders.ApprovalStatus;
import com.tomatolive.backend.riders.RiderCapacity;
import com.tomatolive.backend.riders.RiderRegistry;
import com.tomatolive.backend.shared.ApiException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Rider profiles, approval and the capacity counter. */
@Service
@RequiredArgsConstructor
@Transactional
class RiderService implements RiderRegistry, RiderCapacity {

	private final RiderRepository riders;
	private final RiderProperties properties;

	@Override
	public void registerPending(UUID userId, UUID fleetId, UUID outletId) {
		riders.save(new Rider(userId, fleetId, outletId, properties.defaultCapacity(), ApprovalStatus.PENDING));
	}

	@Override
	public void registerApproved(List<UUID> userIds, UUID fleetId, int capacity) {
		riders.saveAll(userIds.stream()
				.map(id -> new Rider(id, fleetId, null, capacity, ApprovalStatus.APPROVED)).toList());
	}

	/** Records the outlet's decision about one of its own riders. */
	public void decide(UUID outletId, UUID riderId, ApprovalStatus decision) {
		if (decision == ApprovalStatus.PENDING) {
			throw ApiException.invalid("decision", "must be APPROVED or REJECTED");
		}
		if (riders.decide(riderId, outletId, decision) == 0) {
			throw ApiException.notFound("RIDER_NOT_FOUND", "This outlet has no such rider.");
		}
	}

	@Override
	public boolean claim(UUID riderId) {
		return riders.claimPlace(riderId) == 1;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public LockedRider lockFirst(List<UUID> riderIds) {
		UUID chosen = riders.lockFirstUnlocked(riderIds.toArray(UUID[]::new)).orElseGet(riderIds::getFirst);
		return new LockedRider(chosen, riders.lockFreePlaces(chosen));
	}

	@Override
	public void release(UUID riderId) {
		riders.releasePlace(riderId);
	}

}
