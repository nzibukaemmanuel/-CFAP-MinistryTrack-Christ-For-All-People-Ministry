--liquibase formatted sql

--changeset cfap:002-ministry-categories
CREATE TABLE ministry_categories (
    id          UUID PRIMARY KEY,
    name        VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(500),
    active      BOOLEAN NOT NULL DEFAULT TRUE
);

--changeset cfap:002-ministries
CREATE TABLE ministries (
    id                UUID PRIMARY KEY,
    name              VARCHAR(150) NOT NULL,
    description       VARCHAR(2000),
    purpose           VARCHAR(2000),
    category_id       UUID REFERENCES ministry_categories (id),
    leader_id         UUID REFERENCES users (id),
    established_on    DATE,
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version           BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_ministries_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE UNIQUE INDEX uq_ministries_name ON ministries (name);
CREATE INDEX ix_ministries_leader ON ministries (leader_id);

CREATE TABLE ministry_members (
    id          UUID PRIMARY KEY,
    ministry_id UUID NOT NULL REFERENCES ministries (id),
    user_id     UUID NOT NULL REFERENCES users (id),
    member_role VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
    joined_on   DATE NOT NULL DEFAULT CURRENT_DATE,
    left_on     DATE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_ministry_members UNIQUE (ministry_id, user_id),
    CONSTRAINT ck_ministry_members_role CHECK (member_role IN ('LEADER', 'COORDINATOR', 'MEMBER')),
    CONSTRAINT ck_ministry_members_dates CHECK (left_on IS NULL OR left_on >= joined_on)
);
CREATE INDEX ix_ministry_members_user ON ministry_members (user_id);

--changeset cfap:002-settings
CREATE TABLE system_settings (
    setting_key   VARCHAR(100) PRIMARY KEY,
    setting_value VARCHAR(2000),
    description   VARCHAR(500),
    public_setting BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE reporting_periods (
    id         UUID PRIMARY KEY,
    name       VARCHAR(100) NOT NULL UNIQUE,
    period_type VARCHAR(20) NOT NULL,
    start_date DATE NOT NULL,
    end_date   DATE NOT NULL,
    active     BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT ck_reporting_periods_type CHECK (period_type IN ('ANNUAL', 'QUARTERLY', 'MONTHLY')),
    CONSTRAINT ck_reporting_periods_dates CHECK (end_date >= start_date)
);

-- Configurable approval policy: which activities need church-level approval.
CREATE TABLE approval_policies (
    id                 UUID PRIMARY KEY,
    name               VARCHAR(100) NOT NULL UNIQUE,
    ministry_id        UUID REFERENCES ministries (id),
    min_estimated_budget NUMERIC(15, 2),
    requires_church_approval BOOLEAN NOT NULL DEFAULT TRUE,
    active             BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE announcements (
    id          UUID PRIMARY KEY,
    ministry_id UUID REFERENCES ministries (id),
    title       VARCHAR(200) NOT NULL,
    body        VARCHAR(4000) NOT NULL,
    author_id   UUID NOT NULL REFERENCES users (id),
    published_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at  TIMESTAMP WITH TIME ZONE
);
CREATE INDEX ix_announcements_ministry ON announcements (ministry_id, published_at);
