package com.cfap.ministrytrack.reports;

import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "report_reviews")
public class ReportReview {
    public enum Level { MINISTRY, CHURCH }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "report_id") private ActivityReport report;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "reviewer_id") private User reviewer;
    @Enumerated(EnumType.STRING) private Level reviewLevel;
    @Enumerated(EnumType.STRING) private ActivityReport.Status decision;
    private String comments;
    private Instant reviewedAt = Instant.now();

    protected ReportReview() { }

    public ReportReview(ActivityReport report, User reviewer, Level level, ActivityReport.Status decision, String comments) {
        this.report = report; this.reviewer = reviewer; this.reviewLevel = level; this.decision = decision; this.comments = comments;
    }

    public UUID getId() { return id; }
    public User getReviewer() { return reviewer; }
    public Level getReviewLevel() { return reviewLevel; }
    public ActivityReport.Status getDecision() { return decision; }
    public String getComments() { return comments; }
    public Instant getReviewedAt() { return reviewedAt; }
}
