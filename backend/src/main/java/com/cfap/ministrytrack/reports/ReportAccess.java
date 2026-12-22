package com.cfap.ministrytrack.reports;

import com.cfap.ministrytrack.activities.ActivityAssignment;
import com.cfap.ministrytrack.activities.ActivityAssignmentRepository;
import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.security.SecurityUtils;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Reports are internal working documents. The author sees their own (including drafts); the ministry leader and
 * church reviewers see everything that has been submitted. Other members and administrators do not see reports.
 */
@Component
public class ReportAccess {
    private final MinistryAccess ministries;
    private final ActivityAssignmentRepository assignments;

    public ReportAccess(MinistryAccess ministries, ActivityAssignmentRepository assignments) { this.ministries = ministries; this.assignments = assignments; }

    private static UUID me() { return SecurityUtils.currentUserId().orElse(null); }

    public boolean isAuthor(ActivityReport r) { return r.getSubmittedBy().getId().equals(me()); }
    public boolean isMinistryReviewer(ActivityReport r) { return SecurityUtils.hasAuthority("REPORT_REVIEW") && ministries.isLeader(r.getActivity().getMinistry()); }
    public boolean isChurchReviewer() { return SecurityUtils.hasAuthority("REPORT_REVIEW") && SecurityUtils.hasAuthority("REPORT_CHURCH_VIEW"); }

    public boolean canView(ActivityReport r) {
        if (isAuthor(r)) return true;
        if (r.getStatus() == ActivityReport.Status.DRAFT) return false;
        return isMinistryReviewer(r) || SecurityUtils.hasAuthority("REPORT_CHURCH_VIEW");
    }

    /** Authors are the activity's assigned coordinators who hold the report-submission permission. */
    public boolean canAuthor(com.cfap.ministrytrack.activities.Activity a) {
        UUID me = me();
        return me != null && SecurityUtils.hasAuthority("REPORT_SUBMIT")
                && (SecurityUtils.isSystemAdmin() || assignments.existsByActivityIdAndUserIdAndRoleAndRemovedAtIsNull(a.getId(), me, ActivityAssignment.Role.COORDINATOR));
    }
}
