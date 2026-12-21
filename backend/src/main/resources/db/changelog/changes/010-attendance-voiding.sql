--liquibase formatted sql

--changeset cfap:010-attendance-voiding
-- Attendance sessions are never deleted; a mistaken session is voided with a reason and excluded from statistics.
ALTER TABLE attendance_sessions ADD COLUMN voided_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE attendance_sessions ADD COLUMN voided_by UUID REFERENCES users (id);
ALTER TABLE attendance_sessions ADD COLUMN void_reason VARCHAR(1000);
ALTER TABLE attendance_sessions ADD CONSTRAINT ck_attendance_sessions_void CHECK (voided_at IS NULL OR void_reason IS NOT NULL);
