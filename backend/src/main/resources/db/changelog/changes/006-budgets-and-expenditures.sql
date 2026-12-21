--liquibase formatted sql

--changeset cfap:006-budgets
-- Money is always NUMERIC; currency comes from system settings (default RWF).
CREATE TABLE budgets (
    id               UUID PRIMARY KEY,
    activity_id      UUID NOT NULL REFERENCES activities (id),
    requested_amount NUMERIC(15, 2) NOT NULL,
    approved_amount  NUMERIC(15, 2),
    status           VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    justification    VARCHAR(2000),
    decision_comments VARCHAR(2000),
    requested_by     UUID NOT NULL REFERENCES users (id),
    decided_by       UUID REFERENCES users (id),
    decided_at       TIMESTAMP WITH TIME ZONE,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version          BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_budgets_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_budgets_requested CHECK (requested_amount >= 0),
    CONSTRAINT ck_budgets_approved CHECK (approved_amount IS NULL OR approved_amount >= 0),
    CONSTRAINT ck_budgets_approved_set CHECK (status <> 'APPROVED' OR approved_amount IS NOT NULL)
);
CREATE INDEX ix_budgets_activity ON budgets (activity_id);
CREATE INDEX ix_budgets_status ON budgets (status);

--changeset cfap:006-expenditures
CREATE TABLE expense_categories (
    id     UUID PRIMARY KEY,
    name   VARCHAR(100) NOT NULL UNIQUE,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE expenditures (
    id                 UUID PRIMARY KEY,
    activity_id        UUID NOT NULL REFERENCES activities (id),
    budget_id          UUID NOT NULL REFERENCES budgets (id),
    category_id        UUID NOT NULL REFERENCES expense_categories (id),
    amount             NUMERIC(15, 2) NOT NULL,
    spent_on           DATE NOT NULL,
    description        VARCHAR(1000) NOT NULL,
    payment_reference  VARCHAR(100),
    receipt_key        VARCHAR(500),
    receipt_name       VARCHAR(255),
    overspend_explanation VARCHAR(2000),
    recorded_by        UUID NOT NULL REFERENCES users (id),
    recorded_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    voided_at          TIMESTAMP WITH TIME ZONE,
    voided_by          UUID REFERENCES users (id),
    void_reason        VARCHAR(1000),
    CONSTRAINT ck_expenditures_amount CHECK (amount > 0),
    CONSTRAINT ck_expenditures_void CHECK (voided_at IS NULL OR void_reason IS NOT NULL)
);
CREATE INDEX ix_expenditures_activity ON expenditures (activity_id);
CREATE INDEX ix_expenditures_budget ON expenditures (budget_id);
CREATE INDEX ix_expenditures_spent_on ON expenditures (spent_on);
