package com.cfap.ministrytrack.activities;

import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.security.SecurityUtils;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Resource-level authorization for activities.
 * Visibility: the ministry leader and the creator see everything about their activities (including drafts);
 * church-wide viewers (Pastor, Administrator) see everything except other people's drafts; ministry members and
 * assignees only see activities that have been approved. Anything else is reported as 404.
 */
@Component
public class ActivityAccess {
    /** Statuses that ordinary ministry members may see. */
    public static final Set<Activity.Status> PUBLISHED = EnumSet.of(Activity.Status.APPROVED, Activity.Status.IN_PROGRESS,
            Activity.Status.COMPLETED, Activity.Status.DELAYED, Activity.Status.CANCELLED);

    private final MinistryAccess ministries;
    private final ActivityAssignmentRepository assignments;

    public ActivityAccess(MinistryAccess ministries, ActivityAssignmentRepository assignments) {
        this.ministries = ministries; this.assignments = assignments;
    }

    private static UUID me() { return SecurityUtils.currentUserId().orElse(null); }

    public boolean isPlanner(Activity a) { return SecurityUtils.hasAuthority("ACTIVITY_PLAN") && ministries.isLeader(a.getMinistry()); }

    public boolean isApprover() { return SecurityUtils.hasAuthority("ACTIVITY_APPROVE"); }

    private boolean isCoordinator(Activity a) {
        UUID me = me();
        return me != null && SecurityUtils.hasAuthority("ACTIVITY_EXECUTE")
                && (SecurityUtils.isSystemAdmin() || assignments.existsByActivityIdAndUserIdAndRoleAndRemovedAtIsNull(a.getId(), me, ActivityAssignment.Role.COORDINATOR));
    }

    /** Leader of the ministry (with planning permission) or an assigned coordinator. */
    public boolean canExecute(Activity a) { return isPlanner(a) || isCoordinator(a); }

    public boolean canView(Activity a) {
        UUID me = me();
        if (me == null) return false;
        if (a.getCreatedBy().getId().equals(me) || ministries.isLeader(a.getMinistry())) return true;
        if (ministries.viewAll() && a.getStatus() != Activity.Status.DRAFT) return true;
        if (!PUBLISHED.contains(a.getStatus())) return false;
        return ministries.isMember(a.getMinistry().getId()) || assignments.existsByActivityIdAndUserIdAndRemovedAtIsNull(a.getId(), me);
    }
}
