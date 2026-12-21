package com.cfap.ministrytrack.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_logs")
public class AuditLog {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "actor_id") private UUID actorId;
    @Column(name = "actor_email") private String actorEmail;
    private String action;
    @Column(name = "entity_type") private String entityType;
    @Column(name = "entity_id") private String entityId;
    private String details;
    @Column(name = "ip_address") private String ipAddress;
    @Column(name = "occurred_at") private Instant occurredAt = Instant.now();

    protected AuditLog() { }

    public AuditLog(UUID actorId, String actorEmail, String action, String entityType, String entityId,
                    String details, String ipAddress) {
        this.actorId = actorId; this.actorEmail = actorEmail; this.action = action; this.entityType = entityType;
        this.entityId = entityId; this.details = details; this.ipAddress = ipAddress;
    }

    public UUID getId() { return id; }
    public UUID getActorId() { return actorId; }
    public String getActorEmail() { return actorEmail; }
    public String getAction() { return action; }
    public String getEntityType() { return entityType; }
    public String getEntityId() { return entityId; }
    public String getDetails() { return details; }
    public String getIpAddress() { return ipAddress; }
    public Instant getOccurredAt() { return occurredAt; }
}
