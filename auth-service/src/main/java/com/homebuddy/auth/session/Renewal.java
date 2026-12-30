package com.homebuddy.auth.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** The credential in a product's renewal cookie. It works for one product and one sign-in. */
@Entity
@Table(name = "renewals")
class Renewal {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "session_id", nullable = false)
    private UUID sessionId;

    @Column(nullable = false)
    private String client;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Set when its code was presented again. The cookie then only serves to sign out. */
    @Column(name = "ended_at")
    private Instant endedAt;

    protected Renewal() {}

    Renewal(String tokenHash, UUID sessionId, Product product, Instant now) {
        this.tokenHash = tokenHash;
        this.sessionId = sessionId;
        this.client = product.clientId();
        this.createdAt = now;
    }

    UUID getId() {
        return id;
    }

    UUID getSessionId() {
        return sessionId;
    }

    boolean hasEnded() {
        return endedAt != null;
    }

    boolean belongsTo(Product product) {
        return client.equals(product.clientId());
    }
}
