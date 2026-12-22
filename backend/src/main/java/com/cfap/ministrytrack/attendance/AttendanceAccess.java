package com.cfap.ministrytrack.attendance;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.activities.ActivityAssignment;
import com.cfap.ministrytrack.activities.ActivityAssignmentRepository;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.security.SecurityUtils;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Aggregate figures are visible to the ministry leader, church-wide viewers and the recording coordinator.
 * Named attendance is deliberately narrower: only ATTENDANCE_VIEW_INDIVIDUAL holders (Pastor; leader for own ministry).
 * The System Administrator can see aggregates but never named attendance.
 */
@Component
public class AttendanceAccess {
    private final MinistryAccess ministries;
    private final ActivityAssignmentRepository assignments;

    public AttendanceAccess(MinistryAccess ministries, ActivityAssignmentRepository assignments) { this.ministries = ministries; this.assignments = assignments; }

    public boolean isRecorder(Activity a) {
        UUID me = SecurityUtils.currentUserId().orElse(null);
        return me != null && SecurityUtils.hasAuthority("ATTENDANCE_RECORD")
                && (SecurityUtils.isSystemAdmin() || assignments.existsByActivityIdAndUserIdAndRoleAndRemovedAtIsNull(a.getId(), me, ActivityAssignment.Role.COORDINATOR));
    }

    public boolean canViewAggregateMinistry(Ministry m) { return ministries.viewAll() || ministries.isLeader(m); }

    public boolean canViewAggregate(Activity a) { return canViewAggregateMinistry(a.getMinistry()) || isRecorder(a); }

    public boolean canViewIndividual(Activity a) {
        return SecurityUtils.hasAuthority("ATTENDANCE_VIEW_INDIVIDUAL") && (ministries.viewAll() || ministries.isLeader(a.getMinistry()));
    }

    public boolean canViewIndividualMinistry(Ministry m) {
        return SecurityUtils.hasAuthority("ATTENDANCE_VIEW_INDIVIDUAL") && (ministries.viewAll() || ministries.isLeader(m));
    }

    public boolean canVoid(Activity a, AttendanceSession s) {
        UUID me = SecurityUtils.currentUserId().orElse(null);
        return !s.isVoided() && me != null && ((s.getRecordedBy().getId().equals(me) && isRecorder(a)) || ministries.isLeader(a.getMinistry()));
    }
}
