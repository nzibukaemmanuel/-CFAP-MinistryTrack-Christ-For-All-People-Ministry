package com.cfap.ministrytrack.reports;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One row per report version. Approved versions are immutable; a correction is a new version. */
@Entity
@Table(name = "activity_reports")
public class ActivityReport {
    public enum Status { DRAFT, SUBMITTED, UNDER_REVIEW, APPROVED, RETURNED_FOR_REVISION }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "activity_id") private Activity activity;
    private int versionNo = 1;
    @Enumerated(EnumType.STRING) private Status status = Status.DRAFT;
    private LocalDate executedOn;
    private String location;
    private Integer attendeeCount;
    private String achievements;
    private String expectedOutcomes;
    private String actualOutcomes;
    private String challenges;
    private String lessonsLearned;
    private String recommendations;
    private BigDecimal actualExpenditure;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "submitted_by") private User submittedBy;
    private Instant submittedAt;
    @Column(updatable = false) private Instant createdAt;
    private Instant updatedAt;
    @Version private long version;

    protected ActivityReport() { }

    public ActivityReport(Activity activity, int versionNo, User author) { this.activity = activity; this.versionNo = versionNo; this.submittedBy = author; }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public Activity getActivity() { return activity; }
    public int getVersionNo() { return versionNo; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { status = v; }
    public LocalDate getExecutedOn() { return executedOn; }
    public void setExecutedOn(LocalDate v) { executedOn = v; }
    public String getLocation() { return location; }
    public void setLocation(String v) { location = v; }
    public Integer getAttendeeCount() { return attendeeCount; }
    public void setAttendeeCount(Integer v) { attendeeCount = v; }
    public String getAchievements() { return achievements; }
    public void setAchievements(String v) { achievements = v; }
    public String getExpectedOutcomes() { return expectedOutcomes; }
    public void setExpectedOutcomes(String v) { expectedOutcomes = v; }
    public String getActualOutcomes() { return actualOutcomes; }
    public void setActualOutcomes(String v) { actualOutcomes = v; }
    public String getChallenges() { return challenges; }
    public void setChallenges(String v) { challenges = v; }
    public String getLessonsLearned() { return lessonsLearned; }
    public void setLessonsLearned(String v) { lessonsLearned = v; }
    public String getRecommendations() { return recommendations; }
    public void setRecommendations(String v) { recommendations = v; }
    public BigDecimal getActualExpenditure() { return actualExpenditure; }
    public void setActualExpenditure(BigDecimal v) { actualExpenditure = v; }
    public User getSubmittedBy() { return submittedBy; }
    public Instant getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(Instant v) { submittedAt = v; }
    public Instant getUpdatedAt() { return updatedAt; }
}
