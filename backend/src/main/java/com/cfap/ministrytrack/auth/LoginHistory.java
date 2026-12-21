package com.cfap.ministrytrack.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "login_history")
public class LoginHistory {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "user_id") private UUID userId;
    private String email;
    private boolean success;
    @Column(name = "failure_reason") private String failureReason;
    @Column(name = "ip_address") private String ipAddress;
    @Column(name = "user_agent") private String userAgent;
    @Column(name = "occurred_at") private Instant occurredAt = Instant.now();

    protected LoginHistory() { }

    public LoginHistory(UUID userId, String email, boolean success, String failureReason, String ip, String ua) {
        this.userId = userId;
        this.email = email.length() > 255 ? email.substring(0, 255) : email;
        this.success = success; this.failureReason = failureReason; this.ipAddress = ip;
        this.userAgent = ua == null ? null : ua.substring(0, Math.min(300, ua.length()));
    }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public boolean isSuccess() { return success; }
    public String getFailureReason() { return failureReason; }
    public String getIpAddress() { return ipAddress; }
    public String getUserAgent() { return userAgent; }
    public Instant getOccurredAt() { return occurredAt; }
}
