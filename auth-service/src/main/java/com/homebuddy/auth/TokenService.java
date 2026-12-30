package com.homebuddy.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Issues homeBuddy account tokens as defined by the root {@code homebuddy-identity-contract}. */
@Service
@ServerMode
public class TokenService {

    /** Lifetime in single sign-on. A constant, because the root contract limits it. */
    public static final Duration SHORT_LIFETIME = Duration.ofMinutes(15);

    private final SigningKeys keys;
    private final AuthProperties properties;
    private final Clock clock;
    private final AuthMetrics metrics;

    TokenService(SigningKeys keys, AuthProperties properties, Clock clock, AuthMetrics metrics) {
        this.keys = keys;
        this.properties = properties;
        this.clock = clock;
        this.metrics = metrics;
    }

    /**
     * Returns a token with the configured lifetime, for products that still send a password
     * themselves.
     */
    public String issue(UUID accountId, String email) {
        return issue(accountId, email, Duration.ofMillis(properties.tokenExpirationMs()));
    }

    /** Returns a token for single sign-on, which lives for {@link #SHORT_LIFETIME}. */
    public String issueShortLived(UUID accountId, String email) {
        return issue(accountId, email, SHORT_LIFETIME);
    }

    private String issue(UUID accountId, String email, Duration lifetime) {
        Instant now = clock.instant();
        JWTClaimsSet claims =
                new JWTClaimsSet.Builder()
                        .issuer(properties.issuer())
                        .subject(accountId.toString())
                        .audience(properties.audiences())
                        .claim("email", email)
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plus(lifetime)))
                        .build();
        JWSHeader header =
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .type(JOSEObjectType.JWT)
                        .keyID(keys.signingKey().getKeyID())
                        .build();
        try {
            SignedJWT jwt = new SignedJWT(header, claims);
            jwt.sign(new RSASSASigner(keys.signingKey()));
            String token = jwt.serialize();
            metrics.tokenIssued();
            return token;
        } catch (JOSEException e) {
            throw new IllegalStateException("The token cannot be signed", e);
        }
    }
}
