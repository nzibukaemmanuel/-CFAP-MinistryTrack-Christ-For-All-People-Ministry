package com.cfap.ministrytrack.objectives;

import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.security.SecurityUtils;
import org.springframework.stereotype.Component;

/** Church objectives are readable by everyone signed in; ministry objectives follow ministry visibility. */
@Component
public class ObjectiveAccess {
    private final MinistryAccess ministries;

    public ObjectiveAccess(MinistryAccess ministries) { this.ministries = ministries; }

    public boolean canView(Objective o) { return o.getScope() == Objective.Scope.CHURCH || ministries.canView(o.getMinistry()); }

    public boolean canManage(Objective o) {
        return o.getScope() == Objective.Scope.CHURCH
                ? SecurityUtils.hasAuthority("OBJECTIVE_CHURCH_MANAGE")
                : SecurityUtils.hasAuthority("OBJECTIVE_MINISTRY_MANAGE") && ministries.isLeader(o.getMinistry());
    }
}
