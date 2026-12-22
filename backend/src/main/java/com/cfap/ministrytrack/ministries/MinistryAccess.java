package com.cfap.ministrytrack.ministries;

import com.cfap.ministrytrack.members.MinistryMemberRepository;
import com.cfap.ministrytrack.security.SecurityUtils;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Resource-level authorization for ministries. Permission authorities say what a role may do in general;
 * this class decides whether the caller may touch THIS ministry (membership / leadership).
 */
@Component
public class MinistryAccess {
    private final MinistryMemberRepository members;

    public MinistryAccess(MinistryMemberRepository members) { this.members = members; }

    public boolean viewAll() { return SecurityUtils.hasAuthority("MINISTRY_VIEW_ALL"); }
    public boolean manage() { return SecurityUtils.hasAuthority("MINISTRY_MANAGE"); }

    public boolean isLeader(Ministry m) {
        if (SecurityUtils.isSystemAdmin()) return true;
        UUID me = SecurityUtils.currentUserId().orElse(null);
        return me != null && m.getLeader() != null && m.getLeader().getId().equals(me);
    }

    public boolean isMember(UUID ministryId) {
        UUID me = SecurityUtils.currentUserId().orElse(null);
        return me != null && members.existsByMinistryIdAndUserIdAndLeftOnIsNull(ministryId, me);
    }

    public boolean canView(Ministry m) { return viewAll() || isLeader(m) || isMember(m.getId()); }

    /** Add/remove members, edit the ministry profile, see member contact details. */
    public boolean canManageMembers(Ministry m) { return manage() || isLeader(m); }
}
