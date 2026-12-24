package com.tomatolive.backend.shared;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The person making the request, read from their token.
 * Controllers receive it as a method parameter.
 *
 * @param outletId the person's outlet, or null for customers, admins and test riders
 * @param eval     true for test accounts made by the test actors endpoint
 */
public record CurrentUser(UUID id, Role role, UUID outletId, boolean eval) {

	/** Reads the person from a token whose signature was already checked. */
	public static CurrentUser from(Jwt token) {
		String outlet = token.getClaimAsString("outlet_id");
		return new CurrentUser(UUID.fromString(token.getSubject()), Role.valueOf(token.getClaimAsString("role")),
				outlet == null ? null : UUID.fromString(outlet), Boolean.TRUE.equals(token.getClaimAsBoolean("eval")));
	}

	/** True when this person works at the given outlet. */
	public boolean staffOf(UUID outlet) {
		return role == Role.OUTLET_STAFF && outlet.equals(outletId);
	}

}
