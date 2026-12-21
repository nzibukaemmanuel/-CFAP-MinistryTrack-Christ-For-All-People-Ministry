package com.cfap.ministrytrack.finance;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A funding request for one activity. Decided budgets are never edited; a rejected one can be revised and resubmitted. */
@Entity
@Table(name = "budgets")
public class Budget {
    public enum Status { DRAFT, SUBMITTED, APPROVED, REJECTED }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "activity_id") private Activity activity;
    private BigDecimal requestedAmount;
    private BigDecimal approvedAmount;
    @Enumerated(EnumType.STRING) private Status status = Status.DRAFT;
    private String justification;
    private String decisionComments;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "requested_by") private User requestedBy;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "decided_by") private User decidedBy;
    private Instant decidedAt;
    @Column(updatable = false) private Instant createdAt;
    private Instant updatedAt;
    @Version private long version;

    protected Budget() { }

    public Budget(Activity activity, User requestedBy) { this.activity = activity; this.requestedBy = requestedBy; }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public Activity getActivity() { return activity; }
    public BigDecimal getRequestedAmount() { return requestedAmount; }
    public void setRequestedAmount(BigDecimal v) { this.requestedAmount = v; }
    public BigDecimal getApprovedAmount() { return approvedAmount; }
    public Status getStatus() { return status; }
    public void setStatus(Status s) { this.status = s; }
    public String getJustification() { return justification; }
    public void setJustification(String v) { this.justification = v; }
    public String getDecisionComments() { return decisionComments; }
    public User getRequestedBy() { return requestedBy; }
    public User getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void decide(Status s, BigDecimal approved, String comments, User by) {
        this.status = s; this.approvedAmount = approved; this.decisionComments = comments; this.decidedBy = by; this.decidedAt = Instant.now();
    }

}
