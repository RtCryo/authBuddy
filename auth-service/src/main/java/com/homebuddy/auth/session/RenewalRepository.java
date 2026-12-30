package com.homebuddy.auth.session;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface RenewalRepository extends JpaRepository<Renewal, UUID> {

    Optional<Renewal> findByTokenHash(String tokenHash);

    @Modifying
    @Query("delete from Renewal r where r.id = :id")
    int end(UUID id);
}
