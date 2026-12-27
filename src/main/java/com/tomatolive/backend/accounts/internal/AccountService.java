package com.tomatolive.backend.accounts.internal;

import com.tomatolive.backend.accounts.TokenIssuer;
import com.tomatolive.backend.accounts.internal.AccountRequests.CustomerSignup;
import com.tomatolive.backend.accounts.internal.AccountRequests.Login;
import com.tomatolive.backend.accounts.internal.AccountRequests.RiderSignup;
import com.tomatolive.backend.outlets.OutletDirectory;
import com.tomatolive.backend.outlets.OutletView;
import com.tomatolive.backend.riders.RiderRegistry;
import com.tomatolive.backend.shared.ApiException;
import com.tomatolive.backend.shared.RateLimits;
import com.tomatolive.backend.shared.Role;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Signup and login. Passwords are stored only as BCrypt hashes. */
@Service
class AccountService {

	private static final int BCRYPT_MAXIMUM_BYTES = 72;

	private final UserAccountRepository users;
	private final OutletDirectory outlets;
	private final RiderRegistry riders;
	private final PasswordEncoder passwords;
	private final TokenIssuer tokens;
	private final RateLimits limits;
	private final String hashForUnknownEmail;

	AccountService(UserAccountRepository users, OutletDirectory outlets, RiderRegistry riders,
			PasswordEncoder passwords, TokenIssuer tokens, RateLimits limits) {
		this.users = users;
		this.outlets = outlets;
		this.riders = riders;
		this.passwords = passwords;
		this.tokens = tokens;
		this.limits = limits;
		this.hashForUnknownEmail = passwords.encode(UUID.randomUUID().toString());
	}

	/** Creates a customer who can log in at once. */
	@Transactional
	public UUID signUp(CustomerSignup request) {
		return create(Role.CUSTOMER, request.email(), request.password(), request.name(), null);
	}

	/** Creates a rider who can log in, but gets no offers until the outlet approves them. */
	@Transactional
	public UUID signUp(RiderSignup request) {
		OutletView outlet = outlets.get(request.outletId());
		UUID id = create(Role.RIDER, request.email(), request.password(), request.name(), outlet.id());
		riders.registerPending(id, outlet.fleetId(), outlet.id());
		return id;
	}

	/** Returns a token. An unknown email and a wrong password give the same answer in the same time. */
	public String logIn(Login request) {
		String email = normalise(request.email());
		limits.countLogin(email);
		var user = users.findByEmail(email);
		String hash = user.map(UserAccount::getPasswordHash).orElse(hashForUnknownEmail);
		boolean matches = fitsTheHash(request.password()) && passwords.matches(request.password(), hash);
		if (user.isEmpty() || !matches) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "Email or password is wrong.");
		}
		limits.loginSucceeded(email);
		return tokens.issue(user.get().toCurrentUser());
	}

	/** True when somebody already uses this email. */
	boolean exists(String email) {
		return users.findByEmail(normalise(email)).isPresent();
	}

	/** Stores a new account and returns its id. */
	UUID create(Role role, String email, String password, String name, UUID outletId) {
		if (!fitsTheHash(password)) {
			throw ApiException.invalid("password", "must be at most 72 bytes");
		}
		try {
			return users.saveAndFlush(
					new UserAccount(role, normalise(email), passwords.encode(password), name.strip(), outletId)).getId();
		}
		catch (DataIntegrityViolationException e) {
			throw ApiException.conflict("EMAIL_TAKEN", "An account with this email already exists.");
		}
	}

	/** BCrypt ignores everything after 72 bytes, so longer passwords are refused. */
	private static boolean fitsTheHash(String password) {
		return password.getBytes(StandardCharsets.UTF_8).length <= BCRYPT_MAXIMUM_BYTES;
	}

	//normalise the email like (Alice@mail.com -> alice@mail.com)
	private static String normalise(String email) {
		return email.strip().toLowerCase(Locale.ROOT);
	}

}
