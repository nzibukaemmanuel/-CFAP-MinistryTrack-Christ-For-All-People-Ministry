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
    /** One thing waiting for this person: how many, and where to go to deal with it. Only items with a count above zero are listed. */
    public record AttentionItem(String key, String label, long count, String link) { }
    public record PortalStats(long publishedLast30Days, long upcomingEvents, long liveNow, long awaitingReview) { }
    public record SecurityHealth(long activeAccounts, long twoStepAccounts, boolean twoStepRequired, long failedSignIns7Days, long lockedAccounts,
                                 long demoAccountsActive, long neverSignedIn) { }
    public record Change(long current, long previous) { }
    public record Trends(Change activitiesCompleted, Change attendance) { }
    public record DepartmentActivity(UUID id, String name, long activitiesLast90Days, Instant lastActivityAt) { }
    public record Dashboard(String scope, Long ministries, Map<String, Long> activitiesByStatus, List<Upcoming> upcoming, Pending pending, Money finance,
                            List<MonthPoint> attendanceTrend, Long activeUsers, String currency,
                            List<AttentionItem> attention, PortalStats portal, SecurityHealth security, Trends trends, List<DepartmentActivity> departments) { }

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
        Trends trends = null;
        List<DepartmentActivity> departments = null;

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
            trends = trends(where, args, trend);
            departments = departments(church, me);
        } else {
            upcoming = upcoming("a.status in ('APPROVED', 'IN_PROGRESS') and a.start_at >= ? and exists (select 1 from activity_assignments s where s.activity_id = a.id "
                    + "and s.user_id = ? and s.removed_at is null)", new Object[] {Timestamp.from(Instant.now()), me});
        }
        Long users = SecurityUtils.hasAuthority("USER_MANAGE") ? count("select count(*) from users where enabled = true") : null;
        String currency = jdbc.query("select setting_value from system_settings where setting_key = 'finance.currency'", rs -> rs.next() ? rs.getString(1) : "RWF");
        return new Dashboard(scope, ministries, byStatus, upcoming, pending, finance, trend, users, currency,
                attention(me, pending), SecurityUtils.hasAuthority("PORTAL_MANAGE") ? portal() : null,
                SecurityUtils.hasAuthority("USER_MANAGE") ? security() : null, trends, departments);
    }

    /** Everything that needs this person, in one list: approvals they can make, posts to review, join requests, unread notifications. */
    private List<AttentionItem> attention(UUID me, Pending pending) {
        List<AttentionItem> items = new ArrayList<>();
        if (pending != null) {
            add(items, "approve-activities", "Activities waiting for your approval", pending.activitiesToApprove(), "/activities?status=SUBMITTED");
            add(items, "review-reports", "Reports waiting for your review", pending.reportsToReview(), "/reports");
            add(items, "decide-budgets", "Budgets waiting for your decision", pending.budgetsToDecide(), "/budgets");
        }
        if (SecurityUtils.hasAuthority("PORTAL_MANAGE")) {
            add(items, "review-posts", "Portal posts waiting for your review", count("select count(*) from portal_posts where status = 'PENDING'"), "/portal-admin");
        }
        if (SecurityUtils.hasAuthority("PRAYER_MANAGE")) add(items, "prayer", "New prayer requests", count("select count(*) from prayer_requests where status = 'NEW'"), "/prayer");
        if (SecurityUtils.hasAuthority("USER_MANAGE")) add(items, "registrations", "Account requests waiting for approval", count("select count(*) from users where registration_status = 'PENDING'"), "/users");
        if (SecurityUtils.hasAuthority("CARE_MANAGE")) {
            add(items, "care-mine", "Care items assigned to you", count("select count(*) from care_items where status = 'OPEN' and owner_id = ?", me), "/care");
            add(items, "care-overdue", "Care items past their due date", count("select count(*) from care_items where status = 'OPEN' and due_on < ?", java.sql.Date.valueOf(java.time.LocalDate.now())), "/care?view=overdue");
        }
        boolean managesAll = SecurityUtils.isSystemAdmin() || SecurityUtils.hasAuthority("MINISTRY_MANAGE");
        long requests = managesAll
                ? count("select count(*) from ministry_join_requests where status = 'PENDING'")
                : count("select count(*) from ministry_join_requests r join ministries m on m.id = r.ministry_id where r.status = 'PENDING' and m.leader_id = ?", me);
        add(items, "join-requests", "People asking to join your departments", requests, "/membership");
        add(items, "notifications", "Unread notifications", count("select count(*) from notifications where user_id = ? and read_at is null", me), "/notifications");
        return items;
    }

    private static void add(List<AttentionItem> items, String key, String label, Long count, String link) {
        if (count != null && count > 0) items.add(new AttentionItem(key, label, count, link));
    }

    private PortalStats portal() {
        Timestamp now = Timestamp.from(Instant.now());
        long published = count("select count(*) from portal_posts where status = 'PUBLISHED' and published_at >= ?", Timestamp.from(Instant.now().minus(java.time.Duration.ofDays(30))));
        long events = count("select count(*) from portal_posts where status = 'PUBLISHED' and kind = 'EVENT' and event_at > ?", now)
                + count("select count(*) from activities a join ministries m on m.id = a.ministry_id where a.status in ('APPROVED', 'IN_PROGRESS') and a.portal_visible = true and m.status = 'ACTIVE' and a.end_at >= ?", now);
        return new PortalStats(published, events, count("select count(*) from portal_posts where status = 'PUBLISHED' and live_now = true"),
                count("select count(*) from portal_posts where status = 'PENDING'"));
    }

    /** For administrators: how well protected the accounts are. Counts only, never names. */
    private SecurityHealth security() {
        Timestamp now = Timestamp.from(Instant.now());
        return new SecurityHealth(
                count("select count(*) from users where enabled = true"),
                count("select count(*) from users where enabled = true and mfa_enabled = true"),
                jdbc.query("select setting_value from system_settings where setting_key = 'security.mfa_required'", rs -> rs.next() && "true".equalsIgnoreCase(rs.getString(1))),
                count("select count(*) from login_history where success = false and occurred_at >= ?", Timestamp.from(Instant.now().minus(java.time.Duration.ofDays(7)))),
                count("select count(*) from users where locked_until > ?", now),
                count("select count(*) from users where enabled = true and (email like '%@demo.cfap.test' or email like '%@example.org')"),
                count("select count(*) from users where enabled = true and last_login_at is null"));
    }

    /** This month against last month, so a number is never shown without something to compare it to. */
    private Trends trends(String where, Object[] args, List<MonthPoint> trend) {
        YearMonth thisMonth = YearMonth.now(), lastMonth = thisMonth.minusMonths(1);
        java.time.ZoneId utc = java.time.ZoneOffset.UTC;
        Timestamp start = Timestamp.from(lastMonth.atDay(1).atStartOfDay(utc).toInstant());
        Timestamp mid = Timestamp.from(thisMonth.atDay(1).atStartOfDay(utc).toInstant());
        Object[] cur = withBounds(args, mid, Timestamp.from(thisMonth.plusMonths(1).atDay(1).atStartOfDay(utc).toInstant()));
        Object[] prev = withBounds(args, start, mid);
        String sql = "select count(*) from activities a where a.status = 'COMPLETED' and a.completed_at >= ? and a.completed_at < ? and " + where;
        Change completed = new Change(count(sql, cur), count(sql, prev));
        long now = 0, before = 0;
        for (MonthPoint p : trend) { if (p.month().equals(thisMonth.toString())) now = p.attendance(); if (p.month().equals(lastMonth.toString())) before = p.attendance(); }
        return new Trends(completed, new Change(now, before));
    }

    private static Object[] withBounds(Object[] args, Timestamp from, Timestamp to) {
        Object[] out = new Object[args.length + 2];
        out[0] = from; out[1] = to;
        System.arraycopy(args, 0, out, 2, args.length);
        return out;
    }

    /** Which departments are active and which have gone quiet: activities that took place or are planned in the last 90 days. */
    private List<DepartmentActivity> departments(boolean church, UUID me) {
        Timestamp since = Timestamp.from(Instant.now().minus(java.time.Duration.ofDays(90))), now = Timestamp.from(Instant.now());
        List<Object> args = new ArrayList<>(List.of(since, now));
        if (!church) args.add(me);
        return jdbc.query("select m.id, m.name, count(case when a.start_at >= ? then 1 end), max(case when a.start_at <= ? then a.start_at end) "
                + "from ministries m left join activities a on a.ministry_id = m.id and a.status in ('APPROVED', 'IN_PROGRESS', 'DELAYED', 'COMPLETED') "
                + "where m.status = 'ACTIVE'" + (church ? "" : " and m.leader_id = ?") + " group by m.id, m.name order by 3 desc, m.name limit 60",
                (rs, i) -> new DepartmentActivity(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3), rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()),
                args.toArray());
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
