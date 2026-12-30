package com.homebuddy.auth.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A browser's sign-in at the auth host. Its codes and renewals are deleted with it by the database.
 */
@Entity
@Table(name = "sign_in_sessions")
class SignInSession {

    /** A sign-in ends when no product was authorized or renewed for this long. */
    static final Duration MAX_IDLE = Duration.ofDays(30);

    /** A sign-in ends this long after the password was entered, even when it is used. */
    static final Duration MAX_AGE = Duration.ofDays(90);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(nullable = false)
    private String base;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_used_at", nullable = false)
    private Instant lastUsedAt;

    protected SignInSession() {}

    SignInSession(String tokenHash, UUID accountId, String base, Instant now) {
        this.tokenHash = tokenHash;
        this.accountId = accountId;
        this.base = base;
        this.createdAt = now;
        this.lastUsedAt = now;
    }

    UUID getId() {
        return id;
    }

    UUID getAccountId() {
        return accountId;
    }

    String getBase() {
        return base;
    }

    /** The end that no use can postpone; the cookies last until then. */
    Instant latestEnd() {
        return createdAt.plus(MAX_AGE);
    }

    boolean isActiveAt(Instant now) {
        return now.isBefore(latestEnd()) && now.isBefore(lastUsedAt.plus(MAX_IDLE));
    }
}
