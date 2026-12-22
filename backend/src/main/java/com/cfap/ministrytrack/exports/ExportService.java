package com.cfap.ministrytrack.exports;

import com.cfap.ministrytrack.activities.ActivityDtos.Summary;
import com.cfap.ministrytrack.activities.ActivityService;
import com.cfap.ministrytrack.attendance.AttendanceDtos.Participation;
import com.cfap.ministrytrack.attendance.AttendanceService;
import com.cfap.ministrytrack.audit.AuditService;
import com.cfap.ministrytrack.common.exception.ApiException;
import com.cfap.ministrytrack.finance.FinanceDtos.MinistryFinance;
import com.cfap.ministrytrack.finance.FinanceService;
import com.cfap.ministrytrack.outreach.OutreachDtos;
import com.cfap.ministrytrack.outreach.OutreachService;
import com.cfap.ministrytrack.objectives.ObjectiveService;
import com.cfap.ministrytrack.reports.ReportService;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds export tables by calling the same services the screens use, so an export can never contain more than the caller
 * may already see: every permission and ministry-scope rule is applied by those services. Every export is audited.
 */
@Service
public class ExportService {
    private static final int MAX_ROWS = 5000;

    private final ActivityService activities;
    private final FinanceService finance;
    private final AttendanceService attendance;
    private final OutreachService outreach;
    private final ObjectiveService objectives;
    private final ReportService reports;
    private final AuditService audit;

    public ExportService(ActivityService activities, FinanceService finance, AttendanceService attendance, OutreachService outreach,
                         ObjectiveService objectives, ReportService reports, AuditService audit) {
        this.objectives = objectives; this.reports = reports;
        this.activities = activities; this.finance = finance; this.attendance = attendance; this.outreach = outreach; this.audit = audit;
    }

    @Transactional
    public ExportTable build(String dataset, UUID ministryId, LocalDate from, LocalDate to) {
        ExportTable table = switch (dataset) {
            case "activities" -> activities(ministryId, from, to);
            case "finance" -> finance(require(ministryId));
            case "participation" -> participation(require(ministryId));
            case "reports" -> reports(ministryId);
            case "objectives" -> objectives(ministryId);
            case "outreach" -> outreach(ministryId, from, to);
            default -> throw new ApiException(HttpStatus.NOT_FOUND, "UNKNOWN_DATASET", "Unknown export");
        };
        audit.record("DATA_EXPORTED", "EXPORT", dataset, "rows=" + table.rows().size() + (ministryId == null ? "" : ", department=" + ministryId));
        return table;
    }

    private static UUID require(UUID ministryId) {
        if (ministryId == null) throw new ApiException(HttpStatus.BAD_REQUEST, "MINISTRY_REQUIRED", "Choose a department for this export");
        return ministryId;
    }

    private static String s(Object o) { return o == null ? "" : o.toString(); }

    private ExportTable activities(UUID ministryId, LocalDate from, LocalDate to) {
        var page = activities.search(null, ministryId, null, from == null ? null : from.atStartOfDay().toInstant(ZoneOffset.UTC),
                to == null ? null : to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC), false, PageRequest.of(0, MAX_ROWS, Sort.by("startAt").and(Sort.by("id"))));
        List<List<String>> rows = new ArrayList<>();
        for (Summary a : page.getContent()) {
            rows.add(List.of(s(a.ministryName()), s(a.title()), s(a.categoryName()), s(a.status()), s(a.priority()), s(a.startAt()), s(a.endAt()), s(a.location()),
                    a.owner() == null ? "" : a.owner().name(), a.progressPercent() + "%"));
        }
        return new ExportTable("Activities", List.of("Department", "Title", "Category", "Status", "Priority", "Starts", "Ends", "Location", "Owner", "Progress"), rows);
    }

    private ExportTable reports(UUID ministryId) {
        var page = reports.search(null, ministryId, null, false, PageRequest.of(0, MAX_ROWS, Sort.by("id")));
        List<List<String>> rows = new ArrayList<>();
        for (var r : page.getContent()) {
            rows.add(List.of(s(r.ministryName()), s(r.activityTitle()), "v" + r.versionNo(), s(r.status()), r.author() == null ? "" : r.author().name(), s(r.submittedAt()), s(r.updatedAt())));
        }
        return new ExportTable("Activity reports", List.of("Department", "Activity", "Version", "Status", "Author", "Submitted", "Updated"), rows);
    }

    private ExportTable objectives(UUID ministryId) {
        var page = objectives.search(null, null, ministryId, null, PageRequest.of(0, MAX_ROWS, Sort.by("id")));
        List<List<String>> rows = new ArrayList<>();
        for (var o : page.getContent()) {
            rows.add(List.of(s(o.scope()), s(o.ministryName()), s(o.title()), s(o.status()), s(o.startDate()), s(o.endDate()),
                    o.progressPercent() == null ? "" : String.format(java.util.Locale.ROOT, "%.0f%%", o.progressPercent()), String.valueOf(o.indicatorCount())));
        }
        return new ExportTable("Objectives and KPIs", List.of("Scope", "Department", "Objective", "Status", "Starts", "Ends", "Progress", "Indicators"), rows);
    }

    private ExportTable finance(UUID ministryId) {
        MinistryFinance f = finance.ministryFinance(ministryId);
        List<List<String>> rows = new ArrayList<>();
        f.activities().forEach(r -> rows.add(List.of(r.activityTitle(), r.activityStatus(), r.approved().toPlainString(), r.spent().toPlainString(), r.remaining().toPlainString(), r.overspent() ? "Yes" : "No")));
        rows.add(List.of("TOTAL", "", f.approved().toPlainString(), f.spent().toPlainString(), f.remaining().toPlainString(), ""));
        return new ExportTable("Budget vs spending - " + f.ministryName() + " (" + f.currency() + ")", List.of("Activity", "Status", "Approved", "Spent", "Remaining", "Overspent"), rows);
    }

    private ExportTable participation(UUID ministryId) {
        Participation p = attendance.participation(ministryId);
        List<List<String>> rows = new ArrayList<>();
        p.months().forEach(m -> rows.add(List.of(m.month(), String.valueOf(m.sessions()), String.valueOf(m.attendance()), String.valueOf(m.firstTimers()))));
        return new ExportTable("Attendance by month - " + p.ministryName(), List.of("Month", "Sessions", "Attendance", "First-timers"), rows);
    }

    private ExportTable outreach(UUID ministryId, LocalDate from, LocalDate to) {
        OutreachDtos.Summary sum = ministryId == null ? outreach.churchSummary(from, to) : outreach.ministrySummary(ministryId, from, to);
        List<List<String>> rows = new ArrayList<>();
        sum.totals().forEach(t -> rows.add(List.of(t.type(), t.label(), String.valueOf(t.quantity()), String.valueOf(t.records()))));
        return new ExportTable(ministryId == null ? "Outreach and spiritual development - church" : "Outreach and spiritual development", List.of("Type", "Indicator", "Total", "Records"), rows);
    }
}
