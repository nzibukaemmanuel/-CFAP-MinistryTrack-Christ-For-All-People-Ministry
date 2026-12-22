package com.cfap.ministrytrack.finance;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.activities.ActivityAssignment;
import com.cfap.ministrytrack.activities.ActivityAssignmentRepository;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.security.SecurityUtils;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Finance visibility is deliberately narrower than activity visibility. Money is visible to people holding FINANCE_VIEW
 * (the Pastor church-wide, a ministry leader for their own ministry) and to the coordinator assigned to the activity.
 * The System Administrator has no finance permission and therefore sees nothing here.
 */
@Component
public class FinanceAccess {
    private final MinistryAccess ministries;
    private final ActivityAssignmentRepository assignments;

    public FinanceAccess(MinistryAccess ministries, ActivityAssignmentRepository assignments) {
        this.ministries = ministries; this.assignments = assignments;
    }

    /** Church-wide or own-ministry finance view for a ministry. */
    public boolean canViewMinistry(Ministry m) {
        return SecurityUtils.hasAuthority("FINANCE_VIEW") && (ministries.viewAll() || ministries.isLeader(m));
    }

    /** The coordinator assigned to this activity who may record spending. */
    public boolean isRecorder(Activity a) {
        UUID me = SecurityUtils.currentUserId().orElse(null);
        return me != null && SecurityUtils.hasAuthority("EXPENDITURE_RECORD")
                && (SecurityUtils.isSystemAdmin() || assignments.existsByActivityIdAndUserIdAndRoleAndRemovedAtIsNull(a.getId(), me, ActivityAssignment.Role.COORDINATOR));
    }

    public boolean canView(Activity a) { return canViewMinistry(a.getMinistry()) || isRecorder(a); }

    public boolean canRequest(Activity a) { return SecurityUtils.hasAuthority("BUDGET_REQUEST") && ministries.isLeader(a.getMinistry()); }

    public boolean canDecide() { return SecurityUtils.hasAuthority("BUDGET_APPROVE"); }
}
