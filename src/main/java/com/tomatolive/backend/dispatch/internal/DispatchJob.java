package com.tomatolive.backend.dispatch.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

/** An order waiting for the dispatch worker. The radius is how far to search this time. */
@Entity
@Table(name = "dispatch_jobs")
@Getter
class DispatchJob {

	@Id
	private Long id;
	private UUID orderId;
	private String status;
	@Column(name = "radius_m")
	private int radiusMetres;
	private Instant runAt;
	private Instant createdAt;

}
