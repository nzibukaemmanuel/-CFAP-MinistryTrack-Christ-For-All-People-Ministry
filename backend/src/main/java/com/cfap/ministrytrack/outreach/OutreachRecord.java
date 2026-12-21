package com.cfap.ministrytrack.outreach;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * An aggregate, non-identifying outreach or spiritual-development indicator for a period.
 * By design there are no per-person spiritual scores or pastoral-care notes. Voided, never deleted.
 */
@Entity
@Table(name = "outreach_records")
public class OutreachRecord {
    public enum Type { SPIRITUAL_DEVELOPMENT, OUTREACH }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "ministry_id") private Ministry ministry;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "activity_id") private Activity activity;
    @Enumerated(EnumType.STRING) private Type recordType;
    private String indicator;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private Integer quantity;
    private String narrative;
    private boolean confidential;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "submitted_by") private User submittedBy;
    @Column(updatable = false) private Instant createdAt = Instant.now();
    private Instant voidedAt;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "voided_by") private User voidedBy;
    private String voidReason;

    protected OutreachRecord() { }

    public OutreachRecord(Ministry ministry, User submittedBy) { this.ministry = ministry; this.submittedBy = submittedBy; }

    public UUID getId() { return id; }
    public Ministry getMinistry() { return ministry; }
    public Activity getActivity() { return activity; }
    public void setActivity(Activity a) { this.activity = a; }
    public Type getRecordType() { return recordType; }
    public void setRecordType(Type t) { this.recordType = t; }
    public String getIndicator() { return indicator; }
    public void setIndicator(String v) { this.indicator = v; }
    public LocalDate getPeriodStart() { return periodStart; }
    public void setPeriodStart(LocalDate v) { this.periodStart = v; }
    public LocalDate getPeriodEnd() { return periodEnd; }
    public void setPeriodEnd(LocalDate v) { this.periodEnd = v; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer v) { this.quantity = v; }
    public String getNarrative() { return narrative; }
    public void setNarrative(String v) { this.narrative = v; }
    public boolean isConfidential() { return confidential; }
    public void setConfidential(boolean v) { this.confidential = v; }
    public User getSubmittedBy() { return submittedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean isVoided() { return voidedAt != null; }
    public String getVoidReason() { return voidReason; }
    public void voidIt(User by, String reason) { this.voidedAt = Instant.now(); this.voidedBy = by; this.voidReason = reason; }
}
