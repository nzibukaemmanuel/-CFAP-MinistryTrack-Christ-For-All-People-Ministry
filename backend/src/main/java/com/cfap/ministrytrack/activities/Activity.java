package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "activities")
public class Activity {
    public enum Status { DRAFT, SUBMITTED, APPROVED, IN_PROGRESS, COMPLETED, DELAYED, CANCELLED }
    public enum Priority { LOW, MEDIUM, HIGH, CRITICAL }
    public enum PlanLevel { ANNUAL, QUARTERLY, MONTHLY }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "ministry_id") private Ministry ministry;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "category_id") private ActivityCategory category;
    private String title;
    private String description;
    private String expectedOutcomes;
    private String targetAudience;
    @Enumerated(EnumType.STRING) private PlanLevel planLevel = PlanLevel.MONTHLY;
    private Instant startAt;
    private Instant endAt;
    private String location;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "owner_id") private User owner;
    private Integer expectedAttendance;
    private BigDecimal estimatedBudget = BigDecimal.ZERO;
    private String requiredResources;
    @Enumerated(EnumType.STRING) private Priority priority = Priority.MEDIUM;
    @Enumerated(EnumType.STRING) private Status status = Status.DRAFT;
    private boolean requiresApproval = true;
    private int progressPercent;
    private String statusReason;
    private String completionSummary;
    private Instant completedAt;
    private String cancellationReason;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "created_by") private User createdBy;
    @Column(updatable = false) private Instant createdAt;
    private Instant updatedAt;
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "activity_objectives", joinColumns = @JoinColumn(name = "activity_id"), inverseJoinColumns = @JoinColumn(name = "objective_id"))
    private java.util.Set<com.cfap.ministrytrack.objectives.Objective> objectives = new java.util.HashSet<>();
    @Version private long version;

    protected Activity() { }

    public Activity(Ministry ministry, ActivityCategory category, User owner, User createdBy) {
        this.ministry = ministry; this.category = category; this.owner = owner; this.createdBy = createdBy;
    }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public Ministry getMinistry() { return ministry; }
    public ActivityCategory getCategory() { return category; }
    public void setCategory(ActivityCategory v) { category = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { title = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { description = v; }
    public String getExpectedOutcomes() { return expectedOutcomes; }
    public void setExpectedOutcomes(String v) { expectedOutcomes = v; }
    public String getTargetAudience() { return targetAudience; }
    public void setTargetAudience(String v) { targetAudience = v; }
    public PlanLevel getPlanLevel() { return planLevel; }
    public void setPlanLevel(PlanLevel v) { planLevel = v; }
    public Instant getStartAt() { return startAt; }
    public void setStartAt(Instant v) { startAt = v; }
    public Instant getEndAt() { return endAt; }
    public void setEndAt(Instant v) { endAt = v; }
    public String getLocation() { return location; }
    public void setLocation(String v) { location = v; }
    public User getOwner() { return owner; }
    public void setOwner(User v) { owner = v; }
    public Integer getExpectedAttendance() { return expectedAttendance; }
    public void setExpectedAttendance(Integer v) { expectedAttendance = v; }
    public BigDecimal getEstimatedBudget() { return estimatedBudget; }
    public void setEstimatedBudget(BigDecimal v) { estimatedBudget = v; }
    public String getRequiredResources() { return requiredResources; }
    public void setRequiredResources(String v) { requiredResources = v; }
    public Priority getPriority() { return priority; }
    public void setPriority(Priority v) { priority = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { status = v; }
    public boolean isRequiresApproval() { return requiresApproval; }
    public void setRequiresApproval(boolean v) { requiresApproval = v; }
    public int getProgressPercent() { return progressPercent; }
    public void setProgressPercent(int v) { progressPercent = v; }
    public String getStatusReason() { return statusReason; }
    public void setStatusReason(String v) { statusReason = v; }
    public String getCompletionSummary() { return completionSummary; }
    public void setCompletionSummary(String v) { completionSummary = v; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant v) { completedAt = v; }
    public String getCancellationReason() { return cancellationReason; }
    public void setCancellationReason(String v) { cancellationReason = v; }
    public java.util.Set<com.cfap.ministrytrack.objectives.Objective> getObjectives() { return objectives; }
    public User getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
