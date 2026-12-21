--liquibase formatted sql

--changeset cfap:005-activity-reports
-- One row per report version. Approved reports are immutable: corrections create a new
-- version (version_no + 1) that supersedes the earlier one.
CREATE TABLE activity_reports (
    id                 UUID PRIMARY KEY,
    activity_id        UUID NOT NULL REFERENCES activities (id),
    version_no         INTEGER NOT NULL DEFAULT 1,
    status             VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    executed_on        DATE,
    location           VARCHAR(300),
    attendee_count     INTEGER,
    achievements       VARCHAR(4000),
    expected_outcomes  VARCHAR(4000),
    actual_outcomes    VARCHAR(4000),
    challenges         VARCHAR(4000),
    lessons_learned    VARCHAR(4000),
    recommendations    VARCHAR(4000),
    actual_expenditure NUMERIC(15, 2),
    submitted_by       UUID NOT NULL REFERENCES users (id),
    submitted_at       TIMESTAMP WITH TIME ZONE,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version            BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_activity_reports_version UNIQUE (activity_id, version_no),
    CONSTRAINT ck_activity_reports_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'UNDER_REVIEW', 'APPROVED', 'RETURNED_FOR_REVISION')),
    CONSTRAINT ck_activity_reports_attendees CHECK (attendee_count IS NULL OR attendee_count >= 0),
    CONSTRAINT ck_activity_reports_spend CHECK (actual_expenditure IS NULL OR actual_expenditure >= 0)
);
CREATE INDEX ix_activity_reports_status ON activity_reports (status);

CREATE TABLE report_reviews (
    id          UUID PRIMARY KEY,
    report_id   UUID NOT NULL REFERENCES activity_reports (id),
    reviewer_id UUID NOT NULL REFERENCES users (id),
    review_level VARCHAR(20) NOT NULL,
    decision    VARCHAR(30) NOT NULL,
    comments    VARCHAR(4000),
    reviewed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_report_reviews_level CHECK (review_level IN ('MINISTRY', 'CHURCH')),
    CONSTRAINT ck_report_reviews_decision CHECK (decision IN ('UNDER_REVIEW', 'APPROVED', 'RETURNED_FOR_REVISION')),
    CONSTRAINT ck_report_reviews_comments CHECK (decision <> 'RETURNED_FOR_REVISION' OR comments IS NOT NULL)
);
CREATE INDEX ix_report_reviews_report ON report_reviews (report_id, reviewed_at);

CREATE TABLE report_attachments (
    id           UUID PRIMARY KEY,
    report_id    UUID NOT NULL REFERENCES activity_reports (id),
    file_name    VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes   BIGINT NOT NULL,
    storage_key  VARCHAR(500) NOT NULL UNIQUE,
    is_photo     BOOLEAN NOT NULL DEFAULT FALSE,
    uploaded_by  UUID NOT NULL REFERENCES users (id),
    uploaded_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_report_attachments_report ON report_attachments (report_id);
