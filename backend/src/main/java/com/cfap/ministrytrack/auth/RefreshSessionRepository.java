package com.cfap.ministrytrack.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshSessionRepository extends JpaRepository<RefreshSession, UUID> {
    Optional<RefreshSession> findByTokenHash(String tokenHash);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshSession s set s.revokedAt = :now where s.familyId = :family and s.revokedAt is null")
    int revokeFamilyAt(@Param("family") UUID family, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshSession s set s.revokedAt = :now where s.userId = :userId and s.revokedAt is null")
    int revokeAllForUserAt(@Param("userId") UUID userId, @Param("now") Instant now);

    default int revokeFamily(UUID family) { return revokeFamilyAt(family, Instant.now()); }
    default int revokeAllForUser(UUID userId) { return revokeAllForUserAt(userId, Instant.now()); }
}
