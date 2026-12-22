--liquibase formatted sql

--changeset cfap:018-feedback
-- General feedback to church leadership, separate from the anonymous per-activity ratings.
-- When submitted anonymously no user id is stored at all.
CREATE TABLE feedback_messages (
    id           UUID PRIMARY KEY,
    user_id      UUID REFERENCES users (id),
    category     VARCHAR(20) NOT NULL,
    subject      VARCHAR(150) NOT NULL,
    message      VARCHAR(4000) NOT NULL,
    status       VARCHAR(20) NOT NULL DEFAULT 'NEW',
    reviewed_by  UUID REFERENCES users (id),
    reviewed_at  TIMESTAMP WITH TIME ZONE,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_feedback_category CHECK (category IN ('SUGGESTION', 'PROBLEM', 'PRAISE', 'QUESTION')),
    CONSTRAINT ck_feedback_status CHECK (status IN ('NEW', 'REVIEWED'))
);
CREATE INDEX ix_feedback_status_created ON feedback_messages (status, created_at DESC);

INSERT INTO permissions (id, code, description) VALUES ('10000000-0000-0000-0000-00000000001b', 'FEEDBACK_VIEW', 'Read and review general feedback');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = 'FEEDBACK_VIEW' WHERE r.code IN ('SYSTEM_ADMIN', 'PASTOR');
