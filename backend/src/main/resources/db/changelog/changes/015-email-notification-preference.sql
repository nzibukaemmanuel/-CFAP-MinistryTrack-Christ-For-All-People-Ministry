--liquibase formatted sql

--changeset cfap:015-email-notification-preference
-- Per-user opt-out for notification emails (in-app notifications are always created). Email delivery itself is off until SMTP is configured.
ALTER TABLE users ADD COLUMN email_notifications BOOLEAN NOT NULL DEFAULT TRUE;
