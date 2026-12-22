--liquibase formatted sql

--changeset cfap:023-two-step-sign-in
-- Two-step sign-in with an authenticator app (TOTP). The secret is stored encrypted, never in plain text.
ALTER TABLE users ADD COLUMN mfa_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN mfa_secret VARCHAR(255);
ALTER TABLE users ADD COLUMN mfa_enrolled_at TIMESTAMP WITH TIME ZONE;
-- the last time-step accepted, so one code cannot be used twice
ALTER TABLE users ADD COLUMN mfa_last_step BIGINT NOT NULL DEFAULT 0;

-- One-time recovery codes for a lost phone. Only a hash is kept; a used code is marked, never deleted.
CREATE TABLE mfa_recovery_codes (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users (id),
    code_hash  VARCHAR(64) NOT NULL,
    used_at    TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_mfa_recovery_user ON mfa_recovery_codes (user_id, code_hash);

-- A short-lived step between "password accepted" and "code accepted". It is not a session and grants nothing.
CREATE TABLE mfa_challenges (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES users (id),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    attempts   INT NOT NULL DEFAULT 0,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO system_settings (setting_key, setting_value, description, public_setting)
VALUES ('security.mfa_required', 'false', 'Require two-step sign-in for every account', FALSE);
