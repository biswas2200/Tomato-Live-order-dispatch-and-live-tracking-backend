package com.tomatolive.backend.accounts.internal;

import com.tomatolive.backend.accounts.internal.AccountRequests.CustomerSignup;
import com.tomatolive.backend.accounts.internal.AccountRequests.LoggedIn;
import com.tomatolive.backend.accounts.internal.AccountRequests.Login;
import com.tomatolive.backend.accounts.internal.AccountRequests.RiderSignup;
import com.tomatolive.backend.accounts.internal.AccountRequests.SignedUp;
import com.tomatolive.backend.shared.TokenProperties;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Public signup and login. */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
class AccountController {

	private final AccountService accounts;
	private final TokenProperties tokens;

	@PostMapping("/signup/customer")
	@ResponseStatus(HttpStatus.CREATED)
	SignedUp signUpCustomer(@Valid @RequestBody CustomerSignup request) {
		return new SignedUp(accounts.signUp(request));
	}

	@PostMapping("/signup/rider")
	@ResponseStatus(HttpStatus.CREATED)
	SignedUp signUpRider(@Valid @RequestBody RiderSignup request) {
		return new SignedUp(accounts.signUp(request));
	}

	@PostMapping("/login")
	LoggedIn logIn(@Valid @RequestBody Login request) {
		return new LoggedIn(accounts.logIn(request), tokens.lifetime().toSeconds());
	}

}
