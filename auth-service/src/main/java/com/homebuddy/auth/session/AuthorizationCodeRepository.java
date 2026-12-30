package com.homebuddy.auth.session;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AuthorizationCodeRepository extends JpaRepository<AuthorizationCode, String> {

    /** Uses up the code. Of several parallel calls, exactly one returns 1. */
    @Modifying
    @Query(
            "update AuthorizationCode c set c.usedAt = :now"
                    + " where c.codeHash = :codeHash and c.usedAt is null")
    int use(String codeHash, Instant now);

    @Modifying
    @Query("update AuthorizationCode c set c.renewalId = :renewalId where c.codeHash = :codeHash")
    int rememberRenewal(String codeHash, UUID renewalId);

    /** Reads the column itself, because an entity loaded before {@link #use} may be outdated. */
    @Query("select c.renewalId from AuthorizationCode c where c.codeHash = :codeHash")
    Optional<UUID> findRenewalId(String codeHash);

    @Modifying
    @Query("delete from AuthorizationCode c where c.expiresAt <= :expiredUntil")
    int deleteExpired(Instant expiredUntil);
}
