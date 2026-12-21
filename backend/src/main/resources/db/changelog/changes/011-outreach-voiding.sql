--liquibase formatted sql

--changeset cfap:011-outreach-voiding
-- Outreach records are never deleted; a mistaken one is voided with a reason and excluded from totals.
ALTER TABLE outreach_records ADD COLUMN voided_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE outreach_records ADD COLUMN voided_by UUID REFERENCES users (id);
ALTER TABLE outreach_records ADD COLUMN void_reason VARCHAR(1000);
ALTER TABLE outreach_records ADD CONSTRAINT ck_outreach_void CHECK (voided_at IS NULL OR void_reason IS NOT NULL);

--changeset cfap:011-outreach-type-length
-- 'SPIRITUAL_DEVELOPMENT' is 21 characters; the original column was VARCHAR(20).
ALTER TABLE outreach_records ALTER COLUMN record_type SET DATA TYPE VARCHAR(30);
