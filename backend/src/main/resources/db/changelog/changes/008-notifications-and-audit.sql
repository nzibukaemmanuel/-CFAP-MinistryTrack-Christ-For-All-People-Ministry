--liquibase formatted sql

--changeset cfap:008-notifications
CREATE TABLE notifications (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users (id),
    type        VARCHAR(40) NOT NULL,
    title       VARCHAR(200) NOT NULL,
    message     VARCHAR(1000),
    entity_type VARCHAR(40),
    entity_id   UUID,
    dedupe_key  VARCHAR(200) NOT NULL,
    read_at     TIMESTAMP WITH TIME ZONE,
    emailed_at  TIMESTAMP WITH TIME ZONE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    -- one notification per (recipient, event): prevents duplicates
    CONSTRAINT uq_notifications_dedupe UNIQUE (user_id, dedupe_key)
);
CREATE INDEX ix_notifications_user_unread ON notifications (user_id, read_at, created_at);

--changeset cfap:008-audit
CREATE TABLE audit_logs (
    id          UUID PRIMARY KEY,
    actor_id    UUID,
    actor_email VARCHAR(255),
    action      VARCHAR(60) NOT NULL,
    entity_type VARCHAR(60) NOT NULL,
    entity_id   VARCHAR(64),
    details     VARCHAR(4000),
    ip_address  VARCHAR(64),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_audit_logs_entity ON audit_logs (entity_type, entity_id);
CREATE INDEX ix_audit_logs_actor ON audit_logs (actor_id, occurred_at);
CREATE INDEX ix_audit_logs_time ON audit_logs (occurred_at);
