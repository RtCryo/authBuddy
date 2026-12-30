package com.homebuddy.auth.session;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface SignInSessionRepository extends JpaRepository<SignInSession, UUID> {

    Optional<SignInSession> findByTokenHash(String tokenHash);

    /**
     * Keeps the session from being deleted until the transaction ends; empty when it is gone. Other
     * transactions can still read it, lock it the same way, and record its use.
     */
    @Query(
            nativeQuery = true,
            value = "select id from sign_in_sessions where id = :id for key share")
    Optional<UUID> keep(UUID id);

    /** Records a use unless a recent one is recorded; parallel requests write at most once. */
    @Modifying
    @Query(
            "update SignInSession s set s.lastUsedAt = :now"
                    + " where s.id = :id and s.lastUsedAt <= :recordedBefore")
    int recordUse(UUID id, Instant now, Instant recordedBefore);

    /** Deletes the session, and through the foreign keys its codes and renewals. */
    @Modifying
    @Query("delete from SignInSession s where s.id = :id")
    int end(UUID id);

    @Modifying
    @Query(
            "delete from SignInSession s"
                    + " where s.createdAt <= :createdUntil or s.lastUsedAt <= :usedUntil")
    int deleteExpired(Instant createdUntil, Instant usedUntil);
}
