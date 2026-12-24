package com.tomatolive.backend.accounts.internal;

import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.NewRow;
import com.tomatolive.backend.shared.Role;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A person who can use the API. */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class UserAccount extends NewRow {

	/** Not a valid BCrypt hash, so no password can ever match it. */
	private static final String NO_PASSWORD = "none";

	@Enumerated(EnumType.STRING)
	private Role role;
	private String email;
	private String passwordHash;
	private String name;
	private UUID outletId;
	private boolean eval;

	UserAccount(Role role, String email, String passwordHash, String name, UUID outletId) {
		super(UUID.randomUUID());
		this.role = role;
		this.email = email;
		this.passwordHash = passwordHash;
		this.name = name;
		this.outletId = outletId;
	}

	static UserAccount forEval(Role role, UUID outletId) {
		String email = UUID.randomUUID() + "@eval.invalid";
		UserAccount account = new UserAccount(role, email, NO_PASSWORD, "Test account", outletId);
		account.eval = true;
		return account;
	}

	CurrentUser toCurrentUser() {
		return new CurrentUser(getId(), role, outletId, eval);
	}

}
