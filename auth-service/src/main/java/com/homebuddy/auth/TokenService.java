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

    /** Lifetime of every token. A constant, because the root contract limits it. */
    public static final Duration LIFETIME = Duration.ofMinutes(15);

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

    /** Returns a token for a sign-in session, which lives for {@link #LIFETIME}. */
    public String issue(UUID accountId, String email) {
        Instant now = clock.instant();
        JWTClaimsSet claims =
                new JWTClaimsSet.Builder()
                        .issuer(properties.issuer())
                        .subject(accountId.toString())
                        .audience(properties.audiences())
                        .claim("email", email)
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plus(LIFETIME)))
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
