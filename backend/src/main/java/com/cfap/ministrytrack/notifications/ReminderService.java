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
 * - a finished activity with no submitted report after 3 days reminds its owner.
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
        return created;
    }

    private record Row(UUID id, UUID owner, String title) { }
}
