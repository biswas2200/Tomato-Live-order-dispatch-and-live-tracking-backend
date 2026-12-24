package com.tomatolive.backend.shared;

import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Transient;
import java.util.UUID;
import lombok.Getter;
import org.springframework.data.domain.Persistable;

/**
 * Base for tables whose ids the application chooses. It tells Spring Data that
 * an object built in code is new, so saving inserts without a lookup first.
 */
@Getter
@MappedSuperclass
public abstract class NewRow implements Persistable<UUID> {

	@Id
	private UUID id;

	@Transient
	private final boolean isNew;

	/** Used by Hibernate for rows that already exist. */
	protected NewRow() {
		this.isNew = false;
	}

	protected NewRow(UUID id) {
		this.id = id;
		this.isNew = true;
	}

}
