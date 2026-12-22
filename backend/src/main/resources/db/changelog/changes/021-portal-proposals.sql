--liquibase formatted sql

--changeset cfap:021-portal-proposals
-- Department leaders propose portal posts; a pastor or the administrator reviews them. A proposal waits in PENDING and is never public.
ALTER TABLE portal_posts ADD COLUMN review_note VARCHAR(500);
ALTER TABLE portal_posts DROP CONSTRAINT ck_portal_posts_status;
ALTER TABLE portal_posts ADD CONSTRAINT ck_portal_posts_status CHECK (status IN ('DRAFT', 'PENDING', 'PUBLISHED', 'ARCHIVED'));

INSERT INTO permissions (id, code, description) VALUES ('10000000-0000-0000-0000-00000000001d', 'PORTAL_PROPOSE', 'Propose portal posts for the department you lead; a portal manager reviews them');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = 'PORTAL_PROPOSE' WHERE r.code IN ('SYSTEM_ADMIN', 'PASTOR', 'MINISTRY_LEADER');
