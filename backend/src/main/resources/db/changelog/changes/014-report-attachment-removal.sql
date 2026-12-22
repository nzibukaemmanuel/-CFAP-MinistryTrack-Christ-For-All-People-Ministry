--liquibase formatted sql

--changeset cfap:014-report-attachment-removal
-- Attachments are removed with a reason, never physically deleted.
ALTER TABLE report_attachments ADD COLUMN removed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE report_attachments ADD COLUMN removed_by UUID REFERENCES users (id);
ALTER TABLE report_attachments ADD COLUMN remove_reason VARCHAR(500);
ALTER TABLE report_attachments ADD CONSTRAINT ck_report_attachments_removed CHECK (removed_at IS NULL OR remove_reason IS NOT NULL);
