package com.tomatolive.backend.shared;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.HexFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Limits calls to the API, after the token was checked. Payment events are not
 * limited: they all come from one provider, and each must be signed.
 */
@RequiredArgsConstructor
class RateLimitFilter extends OncePerRequestFilter {

	private static final RequestMatcher API = PathPatternRequestMatcher.withDefaults().matcher("/api/**");
	private static final RequestMatcher PAYMENTS = PathPatternRequestMatcher.withDefaults()
			.matcher(HttpMethod.POST, "/api/payments/webhook");
	private static final int IPV6_NETWORK_BYTES = 8;

	private final RateLimits limits;
	private final String addressHeader;
	private final HandlerExceptionResolver errors;

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !API.matches(request) || PAYMENTS.matches(request);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		try {
			if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken person) {
				limits.countPerson(person.getName());
			}
			else {
				limits.countAddress(addressOf(request));
			}
		}
		catch (ApiException e) {
			errors.resolveException(request, response, null, e);
			return;
		}
		chain.doFilter(request, response);
	}

	/** One home or phone owns a whole IPv6 network of 64 bits, so that counts as one address. */
	private String addressOf(HttpServletRequest request) {
		String given = addressHeader == null || addressHeader.isBlank() ? null : request.getHeader(addressHeader);
		try {
			InetAddress address = InetAddress.ofLiteral(given == null ? request.getRemoteAddr() : given.strip());
			return address instanceof Inet6Address
					? HexFormat.of().formatHex(address.getAddress(), 0, IPV6_NETWORK_BYTES)
					: address.getHostAddress();
		}
		catch (IllegalArgumentException e) {
			return request.getRemoteAddr();
		}
	}

}
