package com.cfap.ministrytrack.dashboard;

import com.cfap.ministrytrack.security.SecurityUtils;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Role-aware dashboard. Every figure is computed from stored records and limited to the caller's scope:
 * CHURCH (ANALYTICS_CHURCH: all ministries), MINISTRY (ANALYTICS_MINISTRY: ministries they lead) or PERSONAL.
 * Finance figures additionally need FINANCE_VIEW, so the System Administrator never receives them.
 */
@Service
public class DashboardService {
    public record Upcoming(UUID id, String title, String ministryName, Instant startAt, String status) { }
    public record Pending(Long activitiesToApprove, Long reportsToReview, Long budgetsToDecide) { }
    public record Money(BigDecimal approved, BigDecimal spent, BigDecimal remaining) { }
    public record MonthPoint(String month, long attendance) { }
    public record Dashboard(String scope, Long ministries, Map<String, Long> activitiesByStatus, List<Upcoming> upcoming, Pending pending, Money finance,
                            List<MonthPoint> attendanceTrend, Long activeUsers, String currency) { }

    private final JdbcTemplate jdbc;

    public DashboardService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public Dashboard build() {
        UUID me = SecurityUtils.currentUserId().orElseThrow();
        boolean church = SecurityUtils.hasAuthority("ANALYTICS_CHURCH");
        boolean ministry = !church && SecurityUtils.hasAuthority("ANALYTICS_MINISTRY");
        String scope = church ? "CHURCH" : ministry ? "MINISTRY" : "PERSONAL";
        // SQL fragment limiting rows to the caller's ministries; `?` binds the user id for the MINISTRY scope
        String where = church ? "1 = 1" : "a.ministry_id in (select m.id from ministries m where m.leader_id = ?)";
        Object[] args = church ? new Object[0] : new Object[] {me};

        Long ministries = null;
        Map<String, Long> byStatus = null;
        final Map<String, Long> statusCounts = new LinkedHashMap<>();
        Pending pending = null;
        Money finance = null;
        List<MonthPoint> trend = null;
        List<Upcoming> upcoming;

        if (church || ministry) {
            ministries = church ? count("select count(*) from ministries where status = 'ACTIVE'") : count("select count(*) from ministries where leader_id = ?", me);
            byStatus = statusCounts;
            String draftFilter = church ? " and a.status <> 'DRAFT'" : "";
            jdbc.query("select a.status, count(*) from activities a where " + where + draftFilter + " group by a.status order by a.status",
                    rs -> { statusCounts.put(rs.getString(1), rs.getLong(2)); }, args);
            upcoming = upcoming("a.status in ('APPROVED', 'IN_PROGRESS') and a.start_at >= ? and " + where, withNow(args));
            pending = pending(church, where, args);
            if (SecurityUtils.hasAuthority("FINANCE_VIEW")) finance = finance(where, args);
            trend = attendance(where, args);
        } else {
            upcoming = upcoming("a.status in ('APPROVED', 'IN_PROGRESS') and a.start_at >= ? and exists (select 1 from activity_assignments s where s.activity_id = a.id "
                    + "and s.user_id = ? and s.removed_at is null)", new Object[] {Timestamp.from(Instant.now()), me});
        }
        Long users = SecurityUtils.hasAuthority("USER_MANAGE") ? count("select count(*) from users where enabled = true") : null;
        String currency = jdbc.query("select setting_value from system_settings where setting_key = 'finance.currency'", rs -> rs.next() ? rs.getString(1) : "RWF");
        return new Dashboard(scope, ministries, byStatus, upcoming, pending, finance, trend, users, currency);
    }

    private long count(String sql, Object... args) { Long n = jdbc.queryForObject(sql, Long.class, args); return n == null ? 0 : n; }

    private static Object[] withNow(Object[] args) {
        Object[] out = new Object[args.length + 1];
        out[0] = Timestamp.from(Instant.now());
        System.arraycopy(args, 0, out, 1, args.length);
        return out;
    }

    private List<Upcoming> upcoming(String condition, Object[] args) {
        return jdbc.query("select a.id, a.title, m.name, a.start_at, a.status from activities a join ministries m on m.id = a.ministry_id where " + condition
                + " order by a.start_at limit 5", (rs, i) -> new Upcoming(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getTimestamp(4).toInstant(), rs.getString(5)), args);
    }

    /** Work waiting for this person, each count shown only if they hold the permission that lets them act on it. */
    private Pending pending(boolean church, String where, Object[] args) {
        Long activities = SecurityUtils.hasAuthority("ACTIVITY_APPROVE") ? count("select count(*) from activities a where a.status = 'SUBMITTED' and " + where, args) : null;
        Long reports = null;
        if (SecurityUtils.hasAuthority("REPORT_REVIEW")) {
            String status = church ? "UNDER_REVIEW" : "SUBMITTED"; // church reviews forwarded reports; a leader reviews newly submitted ones
            reports = count("select count(*) from activity_reports r join activities a on a.id = r.activity_id where r.status = '" + status + "' and " + where, args);
        }
        Long budgets = SecurityUtils.hasAuthority("BUDGET_APPROVE") ? count("select count(*) from budgets b join activities a on a.id = b.activity_id where b.status = 'SUBMITTED' and " + where, args) : null;
        return new Pending(activities, reports, budgets);
    }

    private Money finance(String where, Object[] args) {
        BigDecimal approved = jdbc.queryForObject("select coalesce(sum(b.approved_amount), 0) from budgets b join activities a on a.id = b.activity_id where b.status = 'APPROVED' and " + where, BigDecimal.class, args);
        BigDecimal spent = jdbc.queryForObject("select coalesce(sum(e.amount), 0) from expenditures e join activities a on a.id = e.activity_id where e.voided_at is null and " + where, BigDecimal.class, args);
        return new Money(approved, spent, approved.subtract(spent));
    }

    /** Attendance per month for the last six months (zero-filled), excluding voided sessions. */
    private List<MonthPoint> attendance(String where, Object[] args) {
        YearMonth first = YearMonth.now().minusMonths(5);
        Map<String, Long> months = new TreeMap<>();
        for (int i = 0; i < 6; i++) months.put(first.plusMonths(i).toString(), 0L);
        Object[] all = new Object[args.length + 1];
        all[0] = java.sql.Date.valueOf(LocalDate.of(first.getYear(), first.getMonth(), 1));
        System.arraycopy(args, 0, all, 1, args.length);
        jdbc.query("select s.session_date, coalesce(s.aggregate_count, (select count(*) from attendance_records r where r.session_id = s.id and r.present = true)) "
                + "from attendance_sessions s join activities a on a.id = s.activity_id where s.voided_at is null and s.session_date >= ? and " + where, rs -> {
            months.merge(YearMonth.from(rs.getDate(1).toLocalDate()).toString(), rs.getLong(2), Long::sum);
        }, all);
        List<MonthPoint> out = new ArrayList<>();
        months.forEach((k, v) -> out.add(new MonthPoint(k, v)));
        return out;
    }
}
