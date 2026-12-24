package com.tomatolive.backend.accounts.internal;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.tomatolive.backend.accounts.TokenIssuer;
import com.tomatolive.backend.shared.CurrentUser;
import com.tomatolive.backend.shared.TokenProperties;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

@Component
class JwtTokenIssuer implements TokenIssuer {

	private final TokenProperties properties;
	private final JwtEncoder encoder;

	JwtTokenIssuer(TokenProperties properties) {
		this.properties = properties;
		this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(properties.key()));
	}

	@Override
	public String issue(CurrentUser user) {
		Instant now = Instant.now();
		JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
				.subject(user.id().toString())
				.issuedAt(now)
				.expiresAt(now.plus(properties.lifetime()))
				.claim("role", user.role().name());
		if (user.outletId() != null) {
			claims.claim("outlet_id", user.outletId().toString());
		}
		if (user.eval()) {
			claims.claim("eval", true);
		}
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
				.getTokenValue();
	}

}
