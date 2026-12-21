--liquibase formatted sql

--changeset cfap:003-objectives
CREATE TABLE objectives (
    id                  UUID PRIMARY KEY,
    scope               VARCHAR(20) NOT NULL,
    ministry_id         UUID REFERENCES ministries (id),
    parent_objective_id UUID REFERENCES objectives (id),
    title               VARCHAR(200) NOT NULL,
    description         VARCHAR(4000),
    expected_outcomes   VARCHAR(4000),
    start_date          DATE NOT NULL,
    end_date            DATE NOT NULL,
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by          UUID NOT NULL REFERENCES users (id),
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version             BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_objectives_scope CHECK (scope IN ('CHURCH', 'MINISTRY')),
    CONSTRAINT ck_objectives_scope_ministry CHECK ((scope = 'MINISTRY' AND ministry_id IS NOT NULL) OR scope = 'CHURCH'),
    CONSTRAINT ck_objectives_status CHECK (status IN ('DRAFT', 'ACTIVE', 'ACHIEVED', 'CLOSED')),
    CONSTRAINT ck_objectives_dates CHECK (end_date >= start_date)
);
CREATE INDEX ix_objectives_ministry ON objectives (ministry_id);
CREATE INDEX ix_objectives_parent ON objectives (parent_objective_id);

--changeset cfap:003-indicators
CREATE TABLE performance_indicators (
    id               UUID PRIMARY KEY,
    objective_id     UUID NOT NULL REFERENCES objectives (id),
    name             VARCHAR(200) NOT NULL,
    measurement_type VARCHAR(20) NOT NULL,
    unit             VARCHAR(40),
    target_value     NUMERIC(18, 4),
    baseline_value   NUMERIC(18, 4) NOT NULL DEFAULT 0,
    lower_is_better  BOOLEAN NOT NULL DEFAULT FALSE,
    active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_indicators_type CHECK (measurement_type IN ('COUNT', 'PERCENTAGE', 'AMOUNT', 'MILESTONE', 'QUALITATIVE'))
);
CREATE INDEX ix_indicators_objective ON performance_indicators (objective_id);

-- Append-only history of measurements; corrections are new rows referencing the prior one.
CREATE TABLE indicator_measurements (
    id                  UUID PRIMARY KEY,
    indicator_id        UUID NOT NULL REFERENCES performance_indicators (id),
    measured_on         DATE NOT NULL,
    actual_value        NUMERIC(18, 4),
    qualitative_rating  VARCHAR(20),
    notes               VARCHAR(2000),
    activity_id         UUID,
    supersedes_id       UUID REFERENCES indicator_measurements (id),
    recorded_by         UUID NOT NULL REFERENCES users (id),
    recorded_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_measurements_rating CHECK (qualitative_rating IS NULL OR qualitative_rating IN ('NOT_MET', 'PARTIALLY_MET', 'MET', 'EXCEEDED')),
    CONSTRAINT ck_measurements_value CHECK (actual_value IS NOT NULL OR qualitative_rating IS NOT NULL)
);
CREATE INDEX ix_measurements_indicator ON indicator_measurements (indicator_id, measured_on);
