package com.cfap.ministrytrack.notifications;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notifications")
public class Notification {
    @Id private UUID id = UUID.randomUUID();
    private UUID userId;
    private String type;
    private String title;
    private String message;
    private String entityType;
    private UUID entityId;
    private String dedupeKey;
    private Instant readAt;
    private Instant emailedAt;
    @Column(updatable = false) private Instant createdAt = Instant.now();

    protected Notification() { }

    public Notification(UUID userId, String type, String title, String message, String entityType, UUID entityId, String dedupeKey) {
        this.userId = userId; this.type = type; this.title = title; this.message = message; this.entityType = entityType; this.entityId = entityId; this.dedupeKey = dedupeKey;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getType() { return type; }
    public String getTitle() { return title; }
    public String getMessage() { return message; }
    public String getEntityType() { return entityType; }
    public UUID getEntityId() { return entityId; }
    public Instant getReadAt() { return readAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void markRead() { if (readAt == null) readAt = Instant.now(); }
}
