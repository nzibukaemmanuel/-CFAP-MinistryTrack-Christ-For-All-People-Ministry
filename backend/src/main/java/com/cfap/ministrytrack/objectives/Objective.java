package com.cfap.ministrytrack.objectives;

import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "objectives")
public class Objective {
    public enum Scope { CHURCH, MINISTRY }
    public enum Status { DRAFT, ACTIVE, ACHIEVED, CLOSED }

    @Id private UUID id = UUID.randomUUID();
    @Enumerated(EnumType.STRING) private Scope scope;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "ministry_id") private Ministry ministry;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "parent_objective_id") private Objective parent;
    private String title;
    private String description;
    private String expectedOutcomes;
    private LocalDate startDate;
    private LocalDate endDate;
    @Enumerated(EnumType.STRING) private Status status = Status.ACTIVE;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "created_by") private User createdBy;
    @Column(updatable = false) private Instant createdAt;
    private Instant updatedAt;
    @Version private long version;

    protected Objective() { }

    public Objective(Scope scope, Ministry ministry, User createdBy) { this.scope = scope; this.ministry = ministry; this.createdBy = createdBy; }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public Scope getScope() { return scope; }
    public Ministry getMinistry() { return ministry; }
    public Objective getParent() { return parent; }
    public void setParent(Objective v) { parent = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { title = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { description = v; }
    public String getExpectedOutcomes() { return expectedOutcomes; }
    public void setExpectedOutcomes(String v) { expectedOutcomes = v; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate v) { startDate = v; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate v) { endDate = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { status = v; }
    public User getCreatedBy() { return createdBy; }
}
