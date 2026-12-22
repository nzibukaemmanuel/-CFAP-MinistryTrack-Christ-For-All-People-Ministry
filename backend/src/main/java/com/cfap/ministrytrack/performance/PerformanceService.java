package com.cfap.ministrytrack.performance;

import com.cfap.ministrytrack.activities.Activity;
import com.cfap.ministrytrack.activities.ActivityRepository;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.common.exception.NotFoundException;
import com.cfap.ministrytrack.ministries.Ministry;
import com.cfap.ministrytrack.ministries.MinistryAccess;
import com.cfap.ministrytrack.ministries.MinistryRepository;
import com.cfap.ministrytrack.objectives.ObjectiveDtos;
import com.cfap.ministrytrack.objectives.ObjectiveService;
import com.cfap.ministrytrack.reports.ActivityReportRepository;
import java.time.Instant;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A ministry's performance, computed from real activity, report and objective records (nothing is estimated). */
@Service
public class PerformanceService {
    public record RecentActivity(UUID id, String title, Instant completedAt) { }

    /**
     * {@code completionRate} = completed / approved-or-later activities (approved, in progress, delayed, completed), as a percentage;
     * null when the ministry has no such activity yet.
     */
    public record Performance(UUID ministryId, String ministryName, long activitiesTotal, Map<String, Long> activitiesByStatus, Double completionRate,
                              Map<String, Long> reportsByStatus, List<ObjectiveDtos.Summary> objectives, Double objectiveProgress,
                              List<RecentActivity> recentlyCompleted) { }

    private final MinistryRepository ministries;
    private final MinistryAccess access;
    private final ActivityRepository activities;
    private final ActivityReportRepository reports;
    private final ObjectiveService objectives;

    public PerformanceService(MinistryRepository ministries, MinistryAccess access, ActivityRepository activities,
                              ActivityReportRepository reports, ObjectiveService objectives) {
        this.ministries = ministries; this.access = access; this.activities = activities; this.reports = reports; this.objectives = objectives;
    }

    @Transactional(readOnly = true)
    public Performance of(UUID ministryId) {
        Ministry m = ministries.findById(ministryId).filter(access::canView).orElseThrow(() -> new NotFoundException("Department not found"));
        boolean leader = access.isLeader(m);
        if (!leader && !access.viewAll()) throw new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Performance figures are for the department leader and church leadership");
        Map<Activity.Status, Long> counts = new EnumMap<>(Activity.Status.class);
        for (Object[] row : activities.countByStatusForMinistry(ministryId)) counts.put((Activity.Status) row[0], (Long) row[1]);
        if (!leader) counts.remove(Activity.Status.DRAFT); // other people's drafts are private to the planner
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (Activity.Status s : Activity.Status.values()) if (counts.containsKey(s)) byStatus.put(s.name(), counts.get(s));
        long completed = counts.getOrDefault(Activity.Status.COMPLETED, 0L);
        long approvedOrLater = completed + counts.getOrDefault(Activity.Status.APPROVED, 0L)
                + counts.getOrDefault(Activity.Status.IN_PROGRESS, 0L) + counts.getOrDefault(Activity.Status.DELAYED, 0L);
        Double rate = approvedOrLater == 0 ? null : Math.round(completed * 1000.0 / approvedOrLater) / 10.0;
        Map<String, Long> reportCounts = new LinkedHashMap<>();
        for (Object[] row : reports.countByStatusForMinistry(ministryId)) reportCounts.put(row[0].toString(), (Long) row[1]);
        var objs = objectives.search(null, "MINISTRY", ministryId, null, PageRequest.of(0, 50, Sort.by("title"))).getContent();
        var recent = activities.findAll((r, q, cb) -> cb.and(cb.equal(r.get("ministry").get("id"), ministryId), cb.equal(r.get("status"), Activity.Status.COMPLETED)),
                PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "completedAt"))).map(a -> new RecentActivity(a.getId(), a.getTitle(), a.getCompletedAt())).getContent();
        var progress = objs.stream().filter(o -> "ACTIVE".equals(o.status()) || "ACHIEVED".equals(o.status())).map(ObjectiveDtos.Summary::progressPercent).toList();
        return new Performance(m.getId(), m.getName(), byStatus.values().stream().mapToLong(Long::longValue).sum(), byStatus, rate, reportCounts, objs,
                com.cfap.ministrytrack.objectives.IndicatorProgress.average(progress), recent);
    }
}
