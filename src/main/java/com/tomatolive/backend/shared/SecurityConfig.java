package com.tomatolive.backend.shared;

import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Every path needs a valid token unless it is listed here as public. */
@Configuration
@EnableMethodSecurity
class SecurityConfig {

	private static final String[] PUBLIC_POSTS = { "/api/auth/**", "/api/payments/webhook", "/api/eval/actors" };
	private static final String[] PUBLIC_GETS = { "/", "/actuator/health/**", "/actuator/info", "/docs/**",
			"/v3/api-docs/**", "/swagger-ui/**" };

	@Bean
	SecurityFilterChain filterChain(HttpSecurity http, RateLimits limits, RateLimitProperties limitProperties,
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) throws Exception {
		return http
				// Tokens travel in a header, never in a cookie, so CSRF does not apply.
				.csrf(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(requests -> requests
						// A stream or error page continues a request that was already checked.
						.dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
						.requestMatchers(HttpMethod.POST, PUBLIC_POSTS).permitAll()
						.requestMatchers(HttpMethod.GET, PUBLIC_GETS).permitAll()
						.requestMatchers(HttpMethod.HEAD, PUBLIC_GETS).permitAll()
						.anyRequest().authenticated())
				.addFilterBefore(new BodyLimitFilter(errors), BearerTokenAuthenticationFilter.class)
				.addFilterAfter(new RateLimitFilter(limits, limitProperties.addressHeader(), errors),
						BearerTokenAuthenticationFilter.class)
				.oauth2ResourceServer(server -> server
						.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> new JwtAuthenticationToken(token,
								List.of(new SimpleGrantedAuthority("ROLE_" + token.getClaimAsString("role"))))))
						.authenticationEntryPoint((request, response, e) -> errors.resolveException(request, response,
								null, e)))
				.exceptionHandling(handling -> handling.accessDeniedHandler((request, response, e) -> errors
						.resolveException(request, response, null, e)))
				.build();
	}

	@Bean
	JwtDecoder jwtDecoder(TokenProperties properties) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(properties.key()).macAlgorithm(MacAlgorithm.HS256)
				.build();
		decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(SecurityConfig::checkContent));
		return decoder;
	}

	/** Refuses a token that never ends, or that does not describe a person. */
	private static OAuth2TokenValidatorResult checkContent(Jwt token) {
		try {
			CurrentUser.from(token);
			if (token.getExpiresAt() != null) {
				return OAuth2TokenValidatorResult.success();
			}
		}
		catch (IllegalArgumentException | NullPointerException e) {
			// Refused below, like a token without an end.
		}
		return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

}
