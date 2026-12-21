package com.cfap.ministrytrack.ministries;

import com.cfap.ministrytrack.users.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "ministries")
public class Ministry {
    public enum Status { ACTIVE, INACTIVE }

    @Id private UUID id = UUID.randomUUID();
    @Column(nullable = false) private String name;
    private String description;
    private String purpose;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "category_id") private MinistryCategory category;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "leader_id") private User leader;
    @Column(name = "established_on") private LocalDate establishedOn;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(nullable = false) private Status status = Status.ACTIVE;
    @Column(name = "created_at", updatable = false) private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;
    @Version private long version;

    protected Ministry() { }

    public Ministry(String name) { this.name = name; }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public void setName(String v) { this.name = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public String getPurpose() { return purpose; }
    public void setPurpose(String v) { this.purpose = v; }
    public MinistryCategory getCategory() { return category; }
    public void setCategory(MinistryCategory v) { this.category = v; }
    public User getLeader() { return leader; }
    public void setLeader(User v) { this.leader = v; }
    public LocalDate getEstablishedOn() { return establishedOn; }
    public void setEstablishedOn(LocalDate v) { this.establishedOn = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { this.status = v; }
    public boolean isActive() { return status == Status.ACTIVE; }
    public Instant getCreatedAt() { return createdAt; }
}
