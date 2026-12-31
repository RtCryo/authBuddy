package com.homebuddy.auth.session;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface RenewalRepository extends JpaRepository<Renewal, UUID> {

    Optional<Renewal> findByTokenHash(String tokenHash);

    @Modifying
    @Query("update Renewal r set r.endedAt = :now where r.id = :id and r.endedAt is null")
    int end(UUID id, Instant now);
}
