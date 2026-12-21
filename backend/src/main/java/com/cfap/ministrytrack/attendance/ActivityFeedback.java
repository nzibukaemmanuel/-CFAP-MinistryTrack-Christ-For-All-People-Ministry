package com.cfap.ministrytrack.attendance;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "activity_feedback")
public class ActivityFeedback {
    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "activity_id") private Activity activity;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id") private User user;
    private int rating;
    private String comments;
    @Column(updatable = false) private Instant createdAt = Instant.now();

    protected ActivityFeedback() { }

    public ActivityFeedback(Activity activity, User user) { this.activity = activity; this.user = user; }

    public UUID getId() { return id; }
    public User getUser() { return user; }
    public int getRating() { return rating; }
    public void setRating(int v) { this.rating = v; }
    public String getComments() { return comments; }
    public void setComments(String v) { this.comments = v; }
}
