package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** One row per approval decision; kept forever so resubmissions show the whole review trail. */
@Entity
@Table(name = "activity_approvals")
public class ActivityApproval {
    public enum Decision { APPROVED, REJECTED, REVISION_REQUESTED }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "activity_id") private Activity activity;
    @Enumerated(EnumType.STRING) private Decision decision;
    private String comments;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "decided_by") private User decidedBy;
    private Instant decidedAt = Instant.now();

    protected ActivityApproval() { }

    public ActivityApproval(Activity activity, Decision decision, String comments, User by) {
        this.activity = activity; this.decision = decision; this.comments = comments; this.decidedBy = by;
    }

    public UUID getId() { return id; }
    public Decision getDecision() { return decision; }
    public String getComments() { return comments; }
    public User getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
}
