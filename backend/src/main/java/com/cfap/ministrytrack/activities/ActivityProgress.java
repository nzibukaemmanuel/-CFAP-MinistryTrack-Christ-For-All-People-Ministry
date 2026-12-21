package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Append-only history: status changes, progress notes, challenges and change requests. Never updated or deleted. */
@Entity
@Table(name = "activity_progress")
public class ActivityProgress {
    public enum Type { STATUS_CHANGE, PROGRESS_UPDATE, CHALLENGE, DELAY_EXPLANATION, SCHEDULE_CHANGE_REQUEST, BUDGET_CHANGE_REQUEST }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "activity_id") private Activity activity;
    @Enumerated(EnumType.STRING) private Type entryType;
    @Enumerated(EnumType.STRING) private Activity.Status fromStatus;
    @Enumerated(EnumType.STRING) private Activity.Status toStatus;
    private Integer progressPercent;
    private String note;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "changed_by") private User changedBy;
    private Instant changedAt = Instant.now();

    protected ActivityProgress() { }

    public ActivityProgress(Activity activity, Type type, Activity.Status from, Activity.Status to, Integer pct, String note, User by) {
        this.activity = activity; this.entryType = type; this.fromStatus = from; this.toStatus = to;
        this.progressPercent = pct; this.note = note; this.changedBy = by;
    }

    public UUID getId() { return id; }
    public Type getEntryType() { return entryType; }
    public Activity.Status getFromStatus() { return fromStatus; }
    public Activity.Status getToStatus() { return toStatus; }
    public Integer getProgressPercent() { return progressPercent; }
    public String getNote() { return note; }
    public User getChangedBy() { return changedBy; }
    public Instant getChangedAt() { return changedAt; }
}
