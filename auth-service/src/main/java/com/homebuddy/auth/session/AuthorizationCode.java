package com.homebuddy.auth.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** An authorization code. It stays for a while after its use so that a second use is noticed. */
@Entity
@Table(name = "authorization_codes")
class AuthorizationCode {

    static final Duration LIFETIME = Duration.ofSeconds(60);

    @Id
    @Column(name = "code_hash", nullable = false, length = 64)
    private String codeHash;

    @Column(name = "session_id", nullable = false)
    private UUID sessionId;

    @Column(nullable = false)
    private String client;

    @Column(name = "redirect_uri", nullable = false)
    private String redirectUri;

    @Column(name = "code_challenge", nullable = false)
    private String codeChallenge;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    /** The renewal that the exchange created; ended when the code is presented again. */
    @Column(name = "renewal_id")
    private UUID renewalId;

    protected AuthorizationCode() {}

    AuthorizationCode(
            String codeHash, UUID sessionId, ProductHost host, String codeChallenge, Instant now) {
        this.codeHash = codeHash;
        this.sessionId = sessionId;
        this.client = host.product().clientId();
        this.redirectUri = host.callback();
        this.codeChallenge = codeChallenge;
        this.expiresAt = now.plus(LIFETIME);
    }

    UUID getSessionId() {
        return sessionId;
    }

    String getCodeChallenge() {
        return codeChallenge;
    }

    boolean belongsTo(ProductHost host) {
        return client.equals(host.product().clientId()) && redirectUri.equals(host.callback());
    }

    boolean isExpiredAt(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
