package com.cfap.ministrytrack.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class MailService {
    private static final Logger log = LoggerFactory.getLogger(MailService.class);
    private final ObjectProvider<JavaMailSender> sender;
    private final AuthProperties props;

    public MailService(ObjectProvider<JavaMailSender> sender, AuthProperties props) {
        this.sender = sender;
        this.props = props;
    }

    public void sendPasswordReset(String to, String link) {
        String body = "A password reset was requested for your CFAP MinistryTrack account.\n\n"
                + "Use this link within " + props.resetTokenTtl().toMinutes() + " minutes:\n" + link
                + "\n\nIf you did not request this, you can ignore this email.";
        JavaMailSender s = sender.getIfAvailable();
        if (props.mailEnabled() && s != null) {
            try {
                SimpleMailMessage m = new SimpleMailMessage();
                m.setFrom(props.mailFrom());
                m.setTo(to);
                m.setSubject("Reset your CFAP MinistryTrack password");
                m.setText(body);
                s.send(m);
            } catch (RuntimeException e) {
                log.error("Failed to send password reset email", e); // never surfaced to the requester
            }
        } else if (props.logMailLinks()) {
            log.info("[DEV ONLY] password reset link for {}: {}", to, link);
        } else {
            log.warn("Password reset requested but email delivery is not configured");
        }
    }
}
