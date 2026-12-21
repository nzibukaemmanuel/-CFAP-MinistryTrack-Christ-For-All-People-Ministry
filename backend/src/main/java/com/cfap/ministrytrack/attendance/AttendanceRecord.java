package com.cfap.ministrytrack.attendance;

import com.cfap.ministrytrack.users.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** A named attendee. Only people with ATTENDANCE_VIEW_INDIVIDUAL can read these. */
@Entity
@Table(name = "attendance_records")
public class AttendanceRecord {
    public enum Category { MEMBER, VISITOR, VOLUNTEER }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "session_id") private AttendanceSession session;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id") private User user;
    private String participantName;
    @Enumerated(EnumType.STRING) private Category participantCategory = Category.MEMBER;
    private boolean firstTime;
    private boolean present = true;
    private Instant recordedAt = Instant.now();

    protected AttendanceRecord() { }

    public AttendanceRecord(AttendanceSession session, User user, String name, Category category, boolean firstTime, boolean present) {
        this.session = session; this.user = user; this.participantName = name; this.participantCategory = category;
        this.firstTime = firstTime; this.present = present;
    }

    public UUID getId() { return id; }
    public AttendanceSession getSession() { return session; }
    public User getUser() { return user; }
    public String getParticipantName() { return participantName; }
    public Category getParticipantCategory() { return participantCategory; }
    public boolean isFirstTime() { return firstTime; }
    public boolean isPresent() { return present; }
}
