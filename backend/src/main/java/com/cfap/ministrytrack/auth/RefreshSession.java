package com.cfap.ministrytrack.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refresh_sessions")
public class RefreshSession {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "user_id") private UUID userId;
    @Column(name = "token_hash") private String tokenHash;
    @Column(name = "family_id") private UUID familyId;
    @Column(name = "issued_at") private Instant issuedAt = Instant.now();
    @Column(name = "expires_at") private Instant expiresAt;
    @Column(name = "revoked_at") private Instant revokedAt;
    @Column(name = "user_agent") private String userAgent;
    @Column(name = "ip_address") private String ipAddress;

    protected RefreshSession() { }

    public RefreshSession(UUID userId, String tokenHash, UUID familyId, Instant expiresAt, String userAgent, String ip) {
        this.userId = userId; this.tokenHash = tokenHash; this.familyId = familyId; this.expiresAt = expiresAt;
        this.userAgent = userAgent == null ? null : userAgent.substring(0, Math.min(300, userAgent.length()));
        this.ipAddress = ip;
    }

    public UUID getUserId() { return userId; }
    public UUID getFamilyId() { return familyId; }
    public Instant getExpiresAt() { return expiresAt; }
    public boolean isRevoked() { return revokedAt != null; }
    public void revoke() { if (revokedAt == null) revokedAt = Instant.now(); }
    public String getUserAgent() { return userAgent; }
}
