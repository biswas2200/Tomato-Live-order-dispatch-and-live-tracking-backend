package com.tomatolive.backend.riders.internal;

import com.tomatolive.backend.riders.ApprovalStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A rider's work profile. The id is the rider's user id. */
@Entity
@Table(name = "riders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class Rider {

	@Id
	private UUID id;
	private UUID fleetId;
	private UUID outletId;
	@Enumerated(EnumType.STRING)
	private ApprovalStatus approvalStatus;
	private int capacity;
	private int activeCount;

	Rider(UUID id, UUID fleetId, UUID outletId, int capacity) {
		this.id = id;
		this.fleetId = fleetId;
		this.outletId = outletId;
		this.capacity = capacity;
		this.approvalStatus = ApprovalStatus.PENDING;
	}

}
