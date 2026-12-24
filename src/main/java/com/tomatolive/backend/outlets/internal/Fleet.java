package com.tomatolive.backend.outlets.internal;

import com.tomatolive.backend.shared.NewRow;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** The group of riders that may serve an outlet. */
@Entity
@Table(name = "fleets")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class Fleet extends NewRow {

	private boolean eval;

	Fleet(boolean eval) {
		super(UUID.randomUUID());
		this.eval = eval;
	}

}
