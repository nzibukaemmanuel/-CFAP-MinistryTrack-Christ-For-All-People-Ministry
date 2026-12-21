--liquibase formatted sql

--changeset cfap:013-document-removal
-- Documents are never physically deleted by users: a mistaken upload is removed with a reason and hidden from lists.
ALTER TABLE activity_documents ADD COLUMN removed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE activity_documents ADD COLUMN removed_by UUID REFERENCES users (id);
ALTER TABLE activity_documents ADD COLUMN remove_reason VARCHAR(500);
ALTER TABLE activity_documents ADD CONSTRAINT ck_activity_documents_removed CHECK (removed_at IS NULL OR remove_reason IS NOT NULL);
