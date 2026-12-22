package com.cfap.ministrytrack.members;

import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.members.MemberDtos.*;
import com.cfap.ministrytrack.members.MinistryMember.MemberRole;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.ministries.MinistryService;
import com.cfap.ministrytrack.users.User;
import com.cfap.ministrytrack.users.UserRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MemberService {
    private final MinistryService ministries;
    private final MinistryAccess access;
    private final MinistryMemberRepository members;
    private final UserRepository users;
    private final AuditService audit;

    public MemberService(MinistryService ministries, MinistryAccess access, MinistryMemberRepository members,
                         UserRepository users, AuditService audit) {
        this.ministries = ministries; this.access = access; this.members = members; this.users = users; this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page<MemberDto> list(UUID ministryId, boolean includeFormer, Pageable pageable) {
        Ministry m = ministries.visible(ministryId);
        boolean contacts = access.canManageMembers(m);
        return members.findPage(ministryId, includeFormer && contacts, pageable).map(mm -> toDto(mm, contacts));
    }

    @Transactional
    public MemberDto add(UUID ministryId, AddMember r) {
        Ministry m = manageable(ministryId);
        if (!m.isActive()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MINISTRY_INACTIVE", "Members cannot be added to an inactive department");
        MemberRole role = r.memberRole() == null ? MemberRole.MEMBER : r.memberRole();
        if (role == MemberRole.LEADER) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "USE_LEADER_ASSIGNMENT", "Assign the department leader through the leader endpoint");
        User u = users.findById(r.userId()).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_USER", "User not found"));
        if (!u.isEnabled()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "USER_DEACTIVATED", "A deactivated user cannot join a department");
        MinistryMember mm = members.findByMinistryIdAndUserId(ministryId, u.getId()).orElse(null);
        if (mm != null && mm.isActive()) throw new ApiException(HttpStatus.CONFLICT, "ALREADY_MEMBER", "This user is already a member");
        if (mm == null) mm = members.save(new MinistryMember(m, u, role)); else mm.rejoin(role);
        audit.record("MINISTRY_MEMBER_ADDED", "Ministry", ministryId, "user=" + u.getId() + "; role=" + role);
        return toDto(mm, true);
    }

    @Transactional
    public MemberDto changeRole(UUID ministryId, UUID userId, MemberRole role) {
        manageable(ministryId);
        if (role == MemberRole.LEADER) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "USE_LEADER_ASSIGNMENT", "Assign the department leader through the leader endpoint");
        MinistryMember mm = activeMember(ministryId, userId);
        if (mm.getMemberRole() == MemberRole.LEADER) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CANNOT_CHANGE_LEADER_ROLE", "Reassign the leader before changing this role");
        mm.setMemberRole(role);
        audit.record("MINISTRY_MEMBER_ROLE_CHANGED", "Ministry", ministryId, "user=" + userId + "; role=" + role);
        return toDto(mm, true);
    }

    /** Leaving is recorded with an end date; the membership row is kept as history. */
    @Transactional
    public void remove(UUID ministryId, UUID userId) {
        manageable(ministryId);
        MinistryMember mm = activeMember(ministryId, userId);
        if (mm.getMemberRole() == MemberRole.LEADER) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CANNOT_REMOVE_LEADER", "Assign a different leader before removing the current one");
        mm.leave();
        audit.record("MINISTRY_MEMBER_REMOVED", "Ministry", ministryId, "user=" + userId);
    }

    @Transactional(readOnly = true)
    public List<Candidate> candidates(UUID ministryId, String q) {
        manageable(ministryId);
        String like = "%" + (q == null ? "" : q.trim().toLowerCase()) + "%";
        return users.findMemberCandidates(ministryId, like, PageRequest.of(0, 20, org.springframework.data.domain.Sort.by("lastName"))).stream()
                .map(u -> new Candidate(u.getId(), u.getFirstName() + " " + u.getLastName(), u.getEmail())).toList();
    }

    private Ministry manageable(UUID ministryId) {
        Ministry m = ministries.visible(ministryId);
        if (!access.canManageMembers(m)) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Only the department leader or an administrator can manage members");
        return m;
    }

    private MinistryMember activeMember(UUID ministryId, UUID userId) {
        return members.findByMinistryIdAndUserId(ministryId, userId).filter(MinistryMember::isActive)
                .orElseThrow(() -> new NotFoundException("Member not found in this department"));
    }

    private static MemberDto toDto(MinistryMember mm, boolean contacts) {
        User u = mm.getUser();
        return new MemberDto(u.getId(), u.getFirstName() + " " + u.getLastName(), mm.getMemberRole(), mm.getJoinedOn(), mm.getLeftOn(),
                contacts ? u.getEmail() : null, contacts ? u.getPhone() : null);
    }
}
