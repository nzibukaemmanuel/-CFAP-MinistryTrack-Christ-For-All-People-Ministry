package com.cfap.ministrytrack.members;

import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.users.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Membership is history-preserving: leaving sets {@code leftOn}; rows are never deleted. */
@Entity
@Table(name = "ministry_members")
public class MinistryMember {
    public enum MemberRole { LEADER, COORDINATOR, MEMBER }

    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "ministry_id") private Ministry ministry;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id") private User user;
    @Enumerated(EnumType.STRING) @Column(name = "member_role", nullable = false) private MemberRole memberRole = MemberRole.MEMBER;
    @Column(name = "joined_on", nullable = false) private LocalDate joinedOn = LocalDate.now();
    @Column(name = "left_on") private LocalDate leftOn;
    @Column(name = "created_at", updatable = false) private Instant createdAt = Instant.now();

    protected MinistryMember() { }

    public MinistryMember(Ministry ministry, User user, MemberRole role) {
        this.ministry = ministry; this.user = user; this.memberRole = role;
    }

    public boolean isActive() { return leftOn == null; }
    public void rejoin(MemberRole role) { this.memberRole = role; this.joinedOn = LocalDate.now(); this.leftOn = null; }
    public void leave() { this.leftOn = LocalDate.now().isBefore(joinedOn) ? joinedOn : LocalDate.now(); }

    public UUID getId() { return id; }
    public Ministry getMinistry() { return ministry; }
    public User getUser() { return user; }
    public MemberRole getMemberRole() { return memberRole; }
    public void setMemberRole(MemberRole r) { this.memberRole = r; }
    public LocalDate getJoinedOn() { return joinedOn; }
    public LocalDate getLeftOn() { return leftOn; }
}
