--liquibase formatted sql

--changeset cfap:016-admin-full-access
-- Decision of the church (2026-12-22): this is a single-church system and the System Administrator may see and do everything.
-- This replaces the original separation of duties; it is a deliberate, documented change.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
WHERE r.code = 'SYSTEM_ADMIN'
  AND NOT EXISTS (SELECT 1 FROM role_permissions rp WHERE rp.role_id = r.id AND rp.permission_id = p.id);
UPDATE roles SET description = 'Full access to every function of the system' WHERE code = 'SYSTEM_ADMIN';
