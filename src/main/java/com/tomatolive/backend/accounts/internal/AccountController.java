package com.tomatolive.backend.accounts.internal;

import com.tomatolive.backend.accounts.internal.AccountRequests.CustomerSignup;
import com.tomatolive.backend.accounts.internal.AccountRequests.LoggedIn;
import com.tomatolive.backend.accounts.internal.AccountRequests.Login;
import com.tomatolive.backend.accounts.internal.AccountRequests.RiderSignup;
import com.tomatolive.backend.accounts.internal.AccountRequests.SignedUp;
import com.tomatolive.backend.shared.ApiGroups;
import com.tomatolive.backend.shared.Refusals;
import com.tomatolive.backend.shared.TokenProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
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

	@Operation(operationId = "signUpCustomer", summary = "Create a customer account", tags = ApiGroups.TOKEN, description = """
			The customer can log in and order at once.""")
	@SecurityRequirements
	@Refusals({
			"409 EMAIL_TAKEN: an account with this email exists" })
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
			@ExampleObject(name = "New customer", value = """
			{ "email": "me@example.com", "password": "at-least-8-characters", "name": "Asha" }""") }))
	@PostMapping("/signup/customer")
	@ResponseStatus(HttpStatus.CREATED)
	SignedUp signUpCustomer(@Valid @RequestBody CustomerSignup request) {
		return new SignedUp(accounts.signUp(request));
	}

	@Operation(operationId = "signUpRider", summary = "Create a rider account", tags = ApiGroups.TOKEN, description = """
			The rider can log in, but gets no offers until the restaurant `outlet_id` approves them.""")
	@SecurityRequirements
	@Refusals({
			"404 OUTLET_NOT_FOUND: no such restaurant",
			"409 EMAIL_TAKEN: an account with this email exists" })
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
			@ExampleObject(name = "New rider of the demo restaurant", value = """
			{ "email": "rider@example.com", "password": "at-least-8-characters", "name": "Ravi", "outlet_id": "00000000-0000-4000-8000-000000000002" }""") }))
	@PostMapping("/signup/rider")
	@ResponseStatus(HttpStatus.CREATED)
	SignedUp signUpRider(@Valid @RequestBody RiderSignup request) {
		return new SignedUp(accounts.signUp(request));
	}

	@Operation(operationId = "logIn", summary = "Way B: log in with email and password", tags = ApiGroups.TOKEN, description = """
			Returns a token that is valid for one hour. Press **Authorize** at the top and paste it.

			The examples are the public demo accounts. The restaurant is `00000000-0000-4000-8000-000000000002`, the rider `00000000-0000-4000-8000-000000000004`.""")
	@SecurityRequirements
	@Refusals({
			"401 BAD_CREDENTIALS: email or password is wrong",
			"429 TOO_MANY_ATTEMPTS: too many wrong passwords for this email" })
	@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(examples = {
			@ExampleObject(name = "Way B: customer", value = """
			{ "email": "customer@demo.example", "password": "tomato-demo" }"""),
			@ExampleObject(name = "Way B: restaurant", value = """
			{ "email": "staff@demo.example", "password": "tomato-demo" }"""),
			@ExampleObject(name = "Way B: rider", value = """
			{ "email": "rider@demo.example", "password": "tomato-demo" }""") }))
	@PostMapping("/login")
	LoggedIn logIn(@Valid @RequestBody Login request) {
		return new LoggedIn(accounts.logIn(request), tokens.lifetime().toSeconds());
	}

}
