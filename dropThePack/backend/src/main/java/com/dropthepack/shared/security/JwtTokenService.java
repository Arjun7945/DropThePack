package com.dropthepack.shared.security;

import com.dropthepack.shared.config.DtpProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** Issues short-lived access tokens. Refresh tokens are opaque and live in the identity module. */
@Service
public class JwtTokenService {

    private final JwtEncoder encoder;
    private final DtpProperties props;
    private final Clock clock;

    public JwtTokenService(JwtEncoder encoder, DtpProperties props, Clock clock) {
        this.encoder = encoder;
        this.props = props;
        this.clock = clock;
    }

    public IssuedToken issueAccessToken(UUID userId, Collection<String> roles) {
        Instant now = clock.instant();
        Instant exp = now.plus(props.security().accessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("dropthepack")
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(exp)
                .claim("roles", roles.stream().sorted().toList())
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new IssuedToken(token, exp);
    }

    /** A signed access token and when it stops being valid. */
    public record IssuedToken(String value, Instant expiresAt) {}
}
