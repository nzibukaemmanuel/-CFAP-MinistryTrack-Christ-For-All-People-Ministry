--liquibase formatted sql

--changeset cfap:022-join-requests
-- A signed-in person asks to join a department; its leader (or an administrator) approves or declines. Rows are never deleted.
CREATE TABLE ministry_join_requests (
    id            UUID PRIMARY KEY,
    ministry_id   UUID NOT NULL REFERENCES ministries (id),
    user_id       UUID NOT NULL REFERENCES users (id),
    status        VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    message       VARCHAR(300),
    decided_by    UUID REFERENCES users (id),
    decided_at    TIMESTAMP WITH TIME ZONE,
    decision_note VARCHAR(500),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_join_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'DECLINED', 'CANCELLED'))
);
CREATE INDEX ix_join_requests_user ON ministry_join_requests (user_id, created_at DESC);
CREATE INDEX ix_join_requests_ministry ON ministry_join_requests (ministry_id, status);
