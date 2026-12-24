package com.tomatolive.backend.accounts.internal;

import com.tomatolive.backend.shared.Role;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A person who can log in. */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class UserAccount {

	@Id
	private UUID id;
	@Enumerated(EnumType.STRING)
	private Role role;
	private String email;
	private String passwordHash;
	private String name;
	private UUID outletId;
	private boolean eval;

	UserAccount(Role role, String email, String passwordHash, String name, UUID outletId) {
		this.id = UUID.randomUUID();
		this.role = role;
		this.email = email;
		this.passwordHash = passwordHash;
		this.name = name;
		this.outletId = outletId;
	}

}
