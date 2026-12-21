package com.cfap.ministrytrack.attendance;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One occasion of an activity. Counts are aggregate; named records are optional and restricted. Voided, never deleted. */
@Entity
@Table(name = "attendance_sessions")
public class AttendanceSession {
    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "activity_id") private Activity activity;
    private LocalDate sessionDate;
    private String title;
    private Integer aggregateCount;
    private int visitorCount;
    private int firstTimerCount;
    private int volunteerCount;
    private String notes;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "recorded_by") private User recordedBy;
    @Column(updatable = false) private Instant createdAt = Instant.now();
    private Instant voidedAt;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "voided_by") private User voidedBy;
    private String voidReason;

    protected AttendanceSession() { }

    public AttendanceSession(Activity activity, User recordedBy) { this.activity = activity; this.recordedBy = recordedBy; }

    public UUID getId() { return id; }
    public Activity getActivity() { return activity; }
    public LocalDate getSessionDate() { return sessionDate; }
    public void setSessionDate(LocalDate v) { this.sessionDate = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { this.title = v; }
    public Integer getAggregateCount() { return aggregateCount; }
    public void setAggregateCount(Integer v) { this.aggregateCount = v; }
    public int getVisitorCount() { return visitorCount; }
    public void setVisitorCount(int v) { this.visitorCount = v; }
    public int getFirstTimerCount() { return firstTimerCount; }
    public void setFirstTimerCount(int v) { this.firstTimerCount = v; }
    public int getVolunteerCount() { return volunteerCount; }
    public void setVolunteerCount(int v) { this.volunteerCount = v; }
    public String getNotes() { return notes; }
    public void setNotes(String v) { this.notes = v; }
    public User getRecordedBy() { return recordedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean isVoided() { return voidedAt != null; }
    public String getVoidReason() { return voidReason; }
    public void voidIt(User by, String reason) { this.voidedAt = Instant.now(); this.voidedBy = by; this.voidReason = reason; }
}
