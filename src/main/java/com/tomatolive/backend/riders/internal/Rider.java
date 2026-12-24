package com.tomatolive.backend.riders.internal;

import com.tomatolive.backend.riders.ApprovalStatus;
import com.tomatolive.backend.shared.NewRow;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
class Rider extends NewRow {

	private UUID fleetId;
	private UUID outletId;
	@Enumerated(EnumType.STRING)
	private ApprovalStatus approvalStatus;
	private int capacity;
	private int activeCount;

	Rider(UUID userId, UUID fleetId, UUID outletId, int capacity, ApprovalStatus approvalStatus) {
		super(userId);
		this.fleetId = fleetId;
		this.outletId = outletId;
		this.capacity = capacity;
		this.approvalStatus = approvalStatus;
	}

}
