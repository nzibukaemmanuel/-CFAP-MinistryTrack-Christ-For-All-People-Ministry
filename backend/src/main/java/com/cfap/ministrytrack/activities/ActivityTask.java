package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "activity_tasks")
public class ActivityTask {
    public enum Status { TODO, IN_PROGRESS, DONE, BLOCKED }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "activity_id") private Activity activity;
    private String title;
    private String description;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "assignee_id") private User assignee;
    private LocalDate dueDate;
    @Enumerated(EnumType.STRING) private Status status = Status.TODO;
    private Instant completedAt;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "created_by") private User createdBy;
    @Column(updatable = false) private Instant createdAt;
    private Instant updatedAt;

    protected ActivityTask() { }

    public ActivityTask(Activity activity, String title, User createdBy) { this.activity = activity; this.title = title; this.createdBy = createdBy; }

    @PrePersist void onCreate() { createdAt = Instant.now(); updatedAt = createdAt; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public Activity getActivity() { return activity; }
    public String getTitle() { return title; }
    public void setTitle(String v) { title = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { description = v; }
    public User getAssignee() { return assignee; }
    public void setAssignee(User v) { assignee = v; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate v) { dueDate = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { status = v; completedAt = v == Status.DONE ? Instant.now() : null; }
    public Instant getCompletedAt() { return completedAt; }
}
