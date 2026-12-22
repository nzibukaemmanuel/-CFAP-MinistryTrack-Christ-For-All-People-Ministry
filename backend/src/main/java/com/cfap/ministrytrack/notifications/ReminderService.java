package com.cfap.ministrytrack.notifications;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Daily in-app reminders. Each reminder is keyed by its activity and the day, so running the job twice never duplicates it.
 * - an approved or in-progress activity starting within 48 hours reminds its owner;
 * - a finished activity with no submitted report after 3 days reminds its owner;
 * - an unfinished task past its due date reminds its assignee (daily);
 * - an activity or budget waiting for a decision for 3 days reminds everyone who can decide (weekly);
 * - an open care item past its due date reminds its owner (daily).
 * Reminders are in-app, and also emailed when email is switched on and configured.
 */
@Service
public class ReminderService {
    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);
    private final JdbcTemplate jdbc;
    private final Notifier notifier;

    public ReminderService(JdbcTemplate jdbc, Notifier notifier) { this.jdbc = jdbc; this.notifier = notifier; }

    @Scheduled(cron = "${cfap.reminders.cron:0 0 7 * * *}")
    public void scheduled() {
        int n = runOnce(Instant.now());
        if (n > 0) log.info("Created {} reminder notifications", n);
    }

    @Transactional
    public int runOnce(Instant now) {
        String day = LocalDate.ofInstant(now, ZoneOffset.UTC).toString();
        int created = 0;
        var upcoming = jdbc.query("select id, owner_id, title from activities where status in ('APPROVED','IN_PROGRESS') and start_at > ? and start_at <= ?",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)),
                java.sql.Timestamp.from(now), java.sql.Timestamp.from(now.plus(48, ChronoUnit.HOURS)));
        for (Row r : upcoming) {
            if (notifier.toUserOnce(r.owner(), "ACTIVITY_SOON:" + r.id() + ":" + day, "ACTIVITY_SOON", "Activity starting soon",
                    r.title() + " starts within 48 hours.", "ACTIVITY", r.id())) created++;
        }
        List<Row> overdue = jdbc.query("select a.id, a.owner_id, a.title from activities a where a.status in ('APPROVED','IN_PROGRESS','COMPLETED') and a.end_at < ? "
                        + "and not exists (select 1 from activity_reports r where r.activity_id = a.id and r.status <> 'DRAFT')",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)),
                java.sql.Timestamp.from(now.minus(3, ChronoUnit.DAYS)));
        for (Row r : overdue) {
            if (notifier.toUserOnce(r.owner(), "REPORT_OVERDUE:" + r.id() + ":" + day, "REPORT_OVERDUE", "Report overdue",
                    "No report has been submitted for " + r.title() + ".", "ACTIVITY", r.id())) created++;
        }
        created += overdueTasks(now, day);
        created += staleApprovals(now);
        created += overdueCare(now, day);
        return created;
    }

    private int overdueTasks(Instant now, String day) {
        int n = 0;
        var rows = jdbc.query("select t.id, t.assignee_id, t.title, a.id, a.title from activity_tasks t join activities a on a.id = t.activity_id "
                + "where t.assignee_id is not null and t.status <> 'DONE' and t.due_date < ? and a.status not in ('CANCELLED', 'COMPLETED')",
                (rs, i) -> new Object[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5)},
                java.sql.Date.valueOf(LocalDate.ofInstant(now, ZoneOffset.UTC)));
        for (Object[] r : rows) {
            if (notifier.toUserOnce((UUID) r[1], "TASK_OVERDUE:" + r[0] + ":" + day, "TASK_OVERDUE", "Task overdue", "“" + r[2] + "” for " + r[4] + " is past its due date.", "ACTIVITY", (UUID) r[3])) n++;
        }
        return n;
    }

    /** Decisions that have waited 3 days nudge every approver once a week, so a quiet approver is reminded without being spammed. */
    private int staleApprovals(Instant now) {
        int n = 0;
        String week = LocalDate.ofInstant(now, ZoneOffset.UTC).get(java.time.temporal.IsoFields.WEEK_BASED_YEAR) + "W" + LocalDate.ofInstant(now, ZoneOffset.UTC).get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        java.sql.Timestamp cutoff = java.sql.Timestamp.from(now.minus(3, ChronoUnit.DAYS));
        var activities = jdbc.query("select id, title from activities where status = 'SUBMITTED' and updated_at < ?", (rs, i) -> new Row(rs.getObject(1, UUID.class), null, rs.getString(2)), cutoff);
        for (Row r : activities) for (UUID u : holders("ACTIVITY_APPROVE"))
            if (notifier.toUserOnce(u, "APPROVAL_WAITING:" + r.id() + ":" + u + ":" + week, "APPROVAL_WAITING", "Approval waiting", r.title() + " has been waiting for a decision for over 3 days.", "ACTIVITY", r.id())) n++;
        var budgets = jdbc.query("select b.id, a.title from budgets b join activities a on a.id = b.activity_id where b.status = 'SUBMITTED' and b.updated_at < ?", (rs, i) -> new Row(rs.getObject(1, UUID.class), null, rs.getString(2)), cutoff);
        for (Row r : budgets) for (UUID u : holders("BUDGET_APPROVE"))
            if (notifier.toUserOnce(u, "BUDGET_WAITING:" + r.id() + ":" + u + ":" + week, "BUDGET_WAITING", "Budget waiting", "The budget for " + r.title() + " has been waiting for a decision for over 3 days.", "BUDGET", r.id())) n++;
        return n;
    }

    private int overdueCare(Instant now, String day) {
        int n = 0;
        var rows = jdbc.query("select id, owner_id from care_items where status = 'OPEN' and due_on < ?", (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), ""),
                java.sql.Date.valueOf(LocalDate.ofInstant(now, ZoneOffset.UTC)));
        // the text never names the person
        for (Row r : rows) if (notifier.toUserOnce(r.owner(), "CARE_OVERDUE:" + r.id() + ":" + day, "CARE_OVERDUE", "Care item overdue", "A care item you own is past its due date.", "CARE_ITEM", r.id())) n++;
        return n;
    }

    private List<UUID> holders(String permission) {
        return jdbc.query("select distinct u.id from users u join user_roles ur on ur.user_id = u.id join role_permissions rp on rp.role_id = ur.role_id join permissions p on p.id = rp.permission_id "
                + "where p.code = ? and u.enabled = true", (rs, i) -> rs.getObject(1, UUID.class), permission);
    }

    private record Row(UUID id, UUID owner, String title) { }
}
