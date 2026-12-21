--liquibase formatted sql

--changeset cfap:007-attendance
CREATE TABLE attendance_sessions (
    id                 UUID PRIMARY KEY,
    activity_id        UUID NOT NULL REFERENCES activities (id),
    session_date       DATE NOT NULL,
    title              VARCHAR(200),
    aggregate_count    INTEGER,
    visitor_count      INTEGER NOT NULL DEFAULT 0,
    first_timer_count  INTEGER NOT NULL DEFAULT 0,
    volunteer_count    INTEGER NOT NULL DEFAULT 0,
    notes              VARCHAR(1000),
    recorded_by        UUID NOT NULL REFERENCES users (id),
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_attendance_sessions_counts CHECK
        (COALESCE(aggregate_count, 0) >= 0 AND visitor_count >= 0 AND first_timer_count >= 0 AND volunteer_count >= 0)
);
CREATE INDEX ix_attendance_sessions_activity ON attendance_sessions (activity_id, session_date);

CREATE TABLE attendance_records (
    id              UUID PRIMARY KEY,
    session_id      UUID NOT NULL REFERENCES attendance_sessions (id),
    user_id         UUID REFERENCES users (id),
    participant_name VARCHAR(200),
    participant_category VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
    first_time      BOOLEAN NOT NULL DEFAULT FALSE,
    present         BOOLEAN NOT NULL DEFAULT TRUE,
    recorded_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_attendance_records_category CHECK (participant_category IN ('MEMBER', 'VISITOR', 'VOLUNTEER')),
    CONSTRAINT ck_attendance_records_identity CHECK (user_id IS NOT NULL OR participant_name IS NOT NULL)
);
CREATE UNIQUE INDEX uq_attendance_records_user ON attendance_records (session_id, user_id);
CREATE INDEX ix_attendance_records_user ON attendance_records (user_id);

--changeset cfap:007-feedback
CREATE TABLE activity_feedback (
    id          UUID PRIMARY KEY,
    activity_id UUID NOT NULL REFERENCES activities (id),
    user_id     UUID NOT NULL REFERENCES users (id),
    rating      INTEGER NOT NULL,
    comments    VARCHAR(2000),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_activity_feedback UNIQUE (activity_id, user_id),
    CONSTRAINT ck_activity_feedback_rating CHECK (rating BETWEEN 1 AND 5)
);

CREATE TABLE activity_interests (
    activity_id UUID NOT NULL REFERENCES activities (id),
    user_id     UUID NOT NULL REFERENCES users (id),
    registered_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (activity_id, user_id)
);

--changeset cfap:007-outreach
-- Aggregate, non-identifying outreach and spiritual-development indicators only.
-- No per-person spiritual scores or pastoral-care notes are stored here by design.
CREATE TABLE outreach_records (
    id               UUID PRIMARY KEY,
    ministry_id      UUID NOT NULL REFERENCES ministries (id),
    activity_id      UUID REFERENCES activities (id),
    record_type      VARCHAR(20) NOT NULL,
    indicator        VARCHAR(40) NOT NULL,
    period_start     DATE NOT NULL,
    period_end       DATE NOT NULL,
    quantity         INTEGER,
    narrative        VARCHAR(4000),
    confidential     BOOLEAN NOT NULL DEFAULT FALSE,
    submitted_by     UUID NOT NULL REFERENCES users (id),
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_outreach_type CHECK (record_type IN ('SPIRITUAL_DEVELOPMENT', 'OUTREACH')),
    CONSTRAINT ck_outreach_dates CHECK (period_end >= period_start),
    CONSTRAINT ck_outreach_quantity CHECK (quantity IS NULL OR quantity >= 0),
    CONSTRAINT ck_outreach_content CHECK (quantity IS NOT NULL OR narrative IS NOT NULL)
);
CREATE INDEX ix_outreach_ministry ON outreach_records (ministry_id, period_start);
