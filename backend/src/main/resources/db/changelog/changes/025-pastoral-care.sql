--liquibase formatted sql

--changeset cfap:025-pastoral-care
-- Visitor follow-up and member care: each item has an owner and a due date. Notes are never deleted.
CREATE TABLE care_items (
    id           UUID PRIMARY KEY,
    kind         VARCHAR(20) NOT NULL,
    person_name  VARCHAR(120) NOT NULL,
    contact      VARCHAR(160),
    summary      VARCHAR(1000) NOT NULL,
    owner_id     UUID NOT NULL REFERENCES users (id),
    due_on       DATE NOT NULL,
    status       VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    outcome      VARCHAR(1000),
    created_by   UUID NOT NULL REFERENCES users (id),
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed_by    UUID REFERENCES users (id),
    closed_at    TIMESTAMP WITH TIME ZONE,
    CONSTRAINT ck_care_kind CHECK (kind IN ('VISITOR_FOLLOWUP', 'CARE_VISIT', 'PRAYER_NEED')),
    CONSTRAINT ck_care_status CHECK (status IN ('OPEN', 'DONE', 'CANCELLED'))
);
CREATE INDEX ix_care_owner_status ON care_items (owner_id, status, due_on);
CREATE INDEX ix_care_status_due ON care_items (status, due_on);

CREATE TABLE care_notes (
    id          UUID PRIMARY KEY,
    item_id     UUID NOT NULL REFERENCES care_items (id),
    author_id   UUID NOT NULL REFERENCES users (id),
    note        VARCHAR(1000) NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_care_notes_item ON care_notes (item_id, created_at);

INSERT INTO permissions (id, code, description) VALUES ('10000000-0000-0000-0000-00000000001f', 'CARE_MANAGE', 'Record and follow up pastoral care and visitor follow-up');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = 'CARE_MANAGE' WHERE r.code IN ('SYSTEM_ADMIN', 'PASTOR');
