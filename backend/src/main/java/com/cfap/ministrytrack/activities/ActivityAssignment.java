package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "activity_assignments")
public class ActivityAssignment {
    public enum Role { COORDINATOR, VOLUNTEER, PARTICIPANT }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "activity_id") private Activity activity;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id") private User user;
    @Enumerated(EnumType.STRING) private Role role;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "assigned_by") private User assignedBy;
    private Instant assignedAt = Instant.now();
    private Instant removedAt;

    protected ActivityAssignment() { }

    public ActivityAssignment(Activity activity, User user, Role role, User assignedBy) {
        this.activity = activity; this.user = user; this.role = role; this.assignedBy = assignedBy;
    }

    public UUID getId() { return id; }
    public Activity getActivity() { return activity; }
    public User getUser() { return user; }
    public Role getRole() { return role; }
    public Instant getAssignedAt() { return assignedAt; }
    public Instant getRemovedAt() { return removedAt; }
    public boolean isActive() { return removedAt == null; }
    /** Re-adding a previously removed assignment reuses the row (unique per activity, user, role). */
    public void reactivate(User by) { removedAt = null; assignedBy = by; assignedAt = Instant.now(); }
    public void remove() { removedAt = Instant.now(); }
}
