package com.cfap.ministrytrack.notifications;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Creates in-app notifications inside the caller's transaction, so a notification exists only if the change it describes was saved.
 * The (user, dedupe key) pair is unique, which prevents duplicates when the same event is processed twice.
 * Each event passes a key containing its own identity (e.g. type:entity:timestamp) so a resubmission notifies again.
 */
@Component
public class Notifier {
    private final NotificationRepository notifications;
    private final JdbcTemplate jdbc;
    private final NotificationMailer mailer;
    private final LiveNotifications live;

    public Notifier(NotificationRepository notifications, JdbcTemplate jdbc, NotificationMailer mailer, LiveNotifications live) { this.notifications = notifications; this.jdbc = jdbc; this.mailer = mailer; this.live = live; }

    public void toUser(UUID userId, UUID actorId, String type, String title, String message, String entityType, UUID entityId) {
        if (userId == null || userId.equals(actorId)) return; // never notify people about their own actions
        String key = type + ":" + entityId + ":" + System.currentTimeMillis();
        if (notifications.existsByUserIdAndDedupeKey(userId, key)) return;
        notifications.save(new Notification(userId, type, title, message, entityType, entityId, key));
        mailer.afterCommit(userId, title);
        live.afterCommit(userId, new LiveNotifications.Push(type, title, message, entityType, entityId));
    }

    /** Idempotent variant for scheduled reminders: the caller supplies the key, so the same reminder is sent at most once per key. */
    public boolean toUserOnce(UUID userId, String key, String type, String title, String message, String entityType, UUID entityId) {
        if (userId == null || notifications.existsByUserIdAndDedupeKey(userId, key)) return false;
        notifications.save(new Notification(userId, type, title, message, entityType, entityId, key));
        mailer.afterCommit(userId, title);
        live.afterCommit(userId, new LiveNotifications.Push(type, title, message, entityType, entityId));
        return true;
    }

    /** Every enabled user whose role grants the permission (e.g. all approvers). */
    public void toPermission(String permission, UUID actorId, String type, String title, String message, String entityType, UUID entityId) {
        List<UUID> ids = jdbc.query("select distinct u.id from users u join user_roles ur on ur.user_id = u.id join role_permissions rp on rp.role_id = ur.role_id "
                + "join permissions p on p.id = rp.permission_id where p.code = ? and u.enabled = true", (rs, i) -> rs.getObject(1, UUID.class), permission);
        ids.forEach(id -> toUser(id, actorId, type, title, message, entityType, entityId));
    }

    /** Everyone currently in a department (e.g. when one of its activities is approved). */
    public void toMinistryMembers(UUID ministryId, UUID actorId, UUID alsoSkip, String type, String title, String message, String entityType, UUID entityId) {
        jdbc.query("select distinct mm.user_id from ministry_members mm join users u on u.id = mm.user_id where mm.ministry_id = ? and mm.left_on is null and u.enabled = true",
                (rs, i) -> rs.getObject(1, UUID.class), ministryId).stream().filter(id -> !id.equals(alsoSkip)).forEach(id -> toUser(id, actorId, type, title, message, entityType, entityId));
    }

    /** Every enabled user (church-wide news such as a new event or a live service). */
    public void toEveryone(UUID actorId, String type, String title, String message, String entityType, UUID entityId) {
        jdbc.query("select id from users where enabled = true", (rs, i) -> rs.getObject(1, UUID.class)).forEach(id -> toUser(id, actorId, type, title, message, entityType, entityId));
    }
}
