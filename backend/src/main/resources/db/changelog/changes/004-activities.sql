--liquibase formatted sql

--changeset cfap:004-activity-categories
CREATE TABLE activity_categories (
    id          UUID PRIMARY KEY,
    name        VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(500),
    active      BOOLEAN NOT NULL DEFAULT TRUE
);

--changeset cfap:004-activities
CREATE TABLE activities (
    id                  UUID PRIMARY KEY,
    ministry_id         UUID NOT NULL REFERENCES ministries (id),
    category_id         UUID NOT NULL REFERENCES activity_categories (id),
    title               VARCHAR(200) NOT NULL,
    description         VARCHAR(4000),
    expected_outcomes   VARCHAR(4000),
    target_audience     VARCHAR(500),
    plan_level          VARCHAR(20) NOT NULL DEFAULT 'MONTHLY',
    start_at            TIMESTAMP WITH TIME ZONE NOT NULL,
    end_at              TIMESTAMP WITH TIME ZONE NOT NULL,
    location            VARCHAR(300),
    owner_id            UUID NOT NULL REFERENCES users (id),
    expected_attendance INTEGER,
    estimated_budget    NUMERIC(15, 2) NOT NULL DEFAULT 0,
    required_resources  VARCHAR(2000),
    priority            VARCHAR(10) NOT NULL DEFAULT 'MEDIUM',
    status              VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    requires_approval   BOOLEAN NOT NULL DEFAULT TRUE,
    progress_percent    INTEGER NOT NULL DEFAULT 0,
    status_reason       VARCHAR(2000),
    completion_summary  VARCHAR(4000),
    completed_at        TIMESTAMP WITH TIME ZONE,
    cancellation_reason VARCHAR(2000),
    created_by          UUID NOT NULL REFERENCES users (id),
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version             BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_activities_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'IN_PROGRESS', 'COMPLETED', 'DELAYED', 'CANCELLED')),
    CONSTRAINT ck_activities_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_activities_plan_level CHECK (plan_level IN ('ANNUAL', 'QUARTERLY', 'MONTHLY')),
    CONSTRAINT ck_activities_dates CHECK (end_at >= start_at),
    CONSTRAINT ck_activities_progress CHECK (progress_percent BETWEEN 0 AND 100),
    CONSTRAINT ck_activities_budget CHECK (estimated_budget >= 0),
    CONSTRAINT ck_activities_attendance CHECK (expected_attendance IS NULL OR expected_attendance >= 0),
    CONSTRAINT ck_activities_cancel_reason CHECK (status <> 'CANCELLED' OR cancellation_reason IS NOT NULL),
    CONSTRAINT ck_activities_completed CHECK (status <> 'COMPLETED' OR (completed_at IS NOT NULL AND completion_summary IS NOT NULL))
);
CREATE INDEX ix_activities_ministry_start ON activities (ministry_id, start_at);
CREATE INDEX ix_activities_status ON activities (status);
CREATE INDEX ix_activities_owner ON activities (owner_id);
CREATE INDEX ix_activities_category ON activities (category_id);

CREATE TABLE activity_objectives (
    activity_id  UUID NOT NULL REFERENCES activities (id),
    objective_id UUID NOT NULL REFERENCES objectives (id),
    PRIMARY KEY (activity_id, objective_id)
);

--changeset cfap:004-assignments-tasks
CREATE TABLE activity_assignments (
    id          UUID PRIMARY KEY,
    activity_id UUID NOT NULL REFERENCES activities (id),
    user_id     UUID NOT NULL REFERENCES users (id),
    role        VARCHAR(20) NOT NULL,
    assigned_by UUID NOT NULL REFERENCES users (id),
    assigned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    removed_at  TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uq_activity_assignments UNIQUE (activity_id, user_id, role),
    CONSTRAINT ck_activity_assignments_role CHECK (role IN ('COORDINATOR', 'VOLUNTEER', 'PARTICIPANT'))
);
CREATE INDEX ix_activity_assignments_user ON activity_assignments (user_id);

CREATE TABLE activity_tasks (
    id            UUID PRIMARY KEY,
    activity_id   UUID NOT NULL REFERENCES activities (id),
    title         VARCHAR(200) NOT NULL,
    description   VARCHAR(2000),
    assignee_id   UUID REFERENCES users (id),
    due_date      DATE,
    status        VARCHAR(20) NOT NULL DEFAULT 'TODO',
    completed_at  TIMESTAMP WITH TIME ZONE,
    created_by    UUID NOT NULL REFERENCES users (id),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_activity_tasks_status CHECK (status IN ('TODO', 'IN_PROGRESS', 'DONE', 'BLOCKED'))
);
CREATE INDEX ix_activity_tasks_activity ON activity_tasks (activity_id);
CREATE INDEX ix_activity_tasks_assignee ON activity_tasks (assignee_id, due_date);

--changeset cfap:004-progress-and-approvals
-- Append-only history of status changes, progress notes, challenges and change requests.
CREATE TABLE activity_progress (
    id             UUID PRIMARY KEY,
    activity_id    UUID NOT NULL REFERENCES activities (id),
    entry_type     VARCHAR(30) NOT NULL,
    from_status    VARCHAR(20),
    to_status      VARCHAR(20),
    progress_percent INTEGER,
    note           VARCHAR(4000),
    changed_by     UUID NOT NULL REFERENCES users (id),
    changed_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_activity_progress_type CHECK (entry_type IN
        ('STATUS_CHANGE', 'PROGRESS_UPDATE', 'CHALLENGE', 'DELAY_EXPLANATION', 'SCHEDULE_CHANGE_REQUEST', 'BUDGET_CHANGE_REQUEST')),
    CONSTRAINT ck_activity_progress_pct CHECK (progress_percent IS NULL OR progress_percent BETWEEN 0 AND 100)
);
CREATE INDEX ix_activity_progress_activity ON activity_progress (activity_id, changed_at);

CREATE TABLE activity_approvals (
    id          UUID PRIMARY KEY,
    activity_id UUID NOT NULL REFERENCES activities (id),
    decision    VARCHAR(30) NOT NULL,
    comments    VARCHAR(2000),
    decided_by  UUID NOT NULL REFERENCES users (id),
    decided_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_activity_approvals_decision CHECK (decision IN ('APPROVED', 'REJECTED', 'REVISION_REQUESTED')),
    CONSTRAINT ck_activity_approvals_comments CHECK (decision = 'APPROVED' OR comments IS NOT NULL)
);
CREATE INDEX ix_activity_approvals_activity ON activity_approvals (activity_id, decided_at);

--changeset cfap:004-documents
CREATE TABLE activity_documents (
    id            UUID PRIMARY KEY,
    activity_id   UUID NOT NULL REFERENCES activities (id),
    file_name     VARCHAR(255) NOT NULL,
    content_type  VARCHAR(100) NOT NULL,
    size_bytes    BIGINT NOT NULL,
    storage_key   VARCHAR(500) NOT NULL UNIQUE,
    kind          VARCHAR(20) NOT NULL DEFAULT 'SUPPORTING',
    uploaded_by   UUID NOT NULL REFERENCES users (id),
    uploaded_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_activity_documents_kind CHECK (kind IN ('SUPPORTING', 'EVIDENCE'))
);
CREATE INDEX ix_activity_documents_activity ON activity_documents (activity_id);

--changeset cfap:004-measurement-activity-fk
ALTER TABLE indicator_measurements ADD CONSTRAINT fk_measurements_activity FOREIGN KEY (activity_id) REFERENCES activities (id);
