package com.tomatolive.backend.accounts.internal;

import com.tomatolive.backend.accounts.AdminSeed;
import com.tomatolive.backend.shared.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Runs the admin seed at startup, from ADMIN_EMAIL and ADMIN_PASSWORD. */
@Component
@RequiredArgsConstructor
class AdminSeeder implements AdminSeed, ApplicationRunner {

	private final AccountService accounts;
	@Value("${accounts.admin-email:}")
	private final String email;
	@Value("${accounts.admin-password:}")
	private final String password;

	@Override
	public void run(ApplicationArguments args) {
		createIfMissing(email, password);
	}

	@Override
	public void createIfMissing(String adminEmail, String adminPassword) {
		if (!adminEmail.isBlank() && !adminPassword.isBlank() && !accounts.exists(adminEmail)) {
			accounts.create(Role.ADMIN, adminEmail, adminPassword, "Operations", null);
		}
	}

}
