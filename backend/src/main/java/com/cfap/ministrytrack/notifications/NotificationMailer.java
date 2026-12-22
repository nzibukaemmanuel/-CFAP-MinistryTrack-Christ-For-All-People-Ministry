package com.cfap.ministrytrack.notifications;

import com.cfap.ministrytrack.auth.AuthProperties;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Optional email copy of an in-app notification. It is sent only after the transaction that created the notification commits,
 * only when email is configured and the user has not opted out, and it carries the title and a link only, never the message body
 * (which may contain amounts or names): details stay behind the sign-in.
 */
@Component
public class NotificationMailer {
    private static final Logger log = LoggerFactory.getLogger(NotificationMailer.class);
    private final ObjectProvider<JavaMailSender> sender;
    private final AuthProperties props;
    private final JdbcTemplate jdbc;
    private final com.cfap.ministrytrack.settings.SettingsService settings;
    private final ExecutorService pool = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "notification-mailer"); t.setDaemon(true); return t; });

    public NotificationMailer(ObjectProvider<JavaMailSender> sender, AuthProperties props, JdbcTemplate jdbc,
                              com.cfap.ministrytrack.settings.SettingsService settings) {
        this.sender = sender; this.props = props; this.jdbc = jdbc; this.settings = settings;
    }

    public void afterCommit(UUID userId, String title) {
        if (!props.mailEnabled() || sender.getIfAvailable() == null) return;
        Runnable job = () -> pool.submit(() -> deliver(userId, title));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { job.run(); }
            });
        } else {
            job.run();
        }
    }

    void deliver(UUID userId, String title) {
        try {
            JavaMailSender s = sender.getIfAvailable();
            if (s == null || !settings.flag("notifications.email_enabled", false)) return; // administrator's master switch
            List<String> to = jdbc.query("select email from users where id = ? and enabled = true and email_notifications = true", (rs, i) -> rs.getString(1), userId);
            if (to.isEmpty()) return;
            SimpleMailMessage m = new SimpleMailMessage();
            m.setFrom(props.mailFrom());
            m.setTo(to.get(0));
            m.setSubject("CFAP MinistryTrack: " + title);
            m.setText(title + "\n\nOpen your notifications: " + props.appBaseUrl() + "/notifications\n\n"
                    + "You can turn these emails off on your Notifications page.");
            s.send(m);
        } catch (RuntimeException e) {
            log.warn("Notification email could not be sent: {}", e.toString()); // never affects the workflow that triggered it
        }
    }
}
