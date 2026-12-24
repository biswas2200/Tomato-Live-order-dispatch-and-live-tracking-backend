package com.tomatolive.backend.accounts.internal;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Bodies of the signup and login endpoints. */
final class AccountRequests {

	private AccountRequests() {
	}

	record CustomerSignup(
			@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(min = 8, max = 72) String password,
			@NotBlank @Size(max = 100) String name) {
	}

	record RiderSignup(
			@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Size(min = 8, max = 72) String password,
			@NotBlank @Size(max = 100) String name,
			@NotNull UUID outletId) {
	}

	record Login(@NotBlank @Size(max = 254) String email, @NotBlank String password) {
	}

	record SignedUp(UUID id) {
	}

	record LoggedIn(String token, long expiresIn) {
	}

}
