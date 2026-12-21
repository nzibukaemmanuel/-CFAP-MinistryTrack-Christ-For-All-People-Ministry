--liquibase formatted sql

--changeset cfap:009-roles
INSERT INTO roles (id, code, name, description) VALUES
 ('00000000-0000-0000-0000-000000000001', 'SYSTEM_ADMIN', 'System Administrator', 'Technical administration; no automatic access to pastoral or financial detail'),
 ('00000000-0000-0000-0000-000000000002', 'PASTOR', 'Pastor / Church Leadership', 'Oversees all ministries'),
 ('00000000-0000-0000-0000-000000000003', 'MINISTRY_LEADER', 'Ministry Leader', 'Manages an assigned ministry'),
 ('00000000-0000-0000-0000-000000000004', 'ACTIVITY_COORDINATOR', 'Activity Coordinator', 'Executes assigned activities'),
 ('00000000-0000-0000-0000-000000000005', 'MINISTRY_MEMBER', 'Ministry Member', 'Participates in ministry activities');

--changeset cfap:009-permissions
INSERT INTO permissions (id, code, description) VALUES
 ('10000000-0000-0000-0000-000000000001', 'USER_MANAGE', 'Create and manage user accounts'),
 ('10000000-0000-0000-0000-000000000002', 'ROLE_MANAGE', 'Assign roles and configure permissions'),
 ('10000000-0000-0000-0000-000000000003', 'SETTINGS_MANAGE', 'Manage system settings and reference data'),
 ('10000000-0000-0000-0000-000000000004', 'AUDIT_VIEW', 'View audit logs'),
 ('10000000-0000-0000-0000-000000000005', 'MINISTRY_VIEW_ALL', 'View every ministry'),
 ('10000000-0000-0000-0000-000000000006', 'MINISTRY_MANAGE', 'Create and edit ministries'),
 ('10000000-0000-0000-0000-000000000007', 'OBJECTIVE_CHURCH_MANAGE', 'Define church-wide objectives'),
 ('10000000-0000-0000-0000-000000000008', 'OBJECTIVE_MINISTRY_MANAGE', 'Define ministry objectives'),
 ('10000000-0000-0000-0000-000000000009', 'ACTIVITY_PLAN', 'Plan and submit activities'),
 ('10000000-0000-0000-0000-00000000000a', 'ACTIVITY_APPROVE', 'Approve or reject activities'),
 ('10000000-0000-0000-0000-00000000000b', 'ACTIVITY_EXECUTE', 'Execute assigned activities'),
 ('10000000-0000-0000-0000-00000000000c', 'REPORT_SUBMIT', 'Submit activity reports'),
 ('10000000-0000-0000-0000-00000000000d', 'REPORT_REVIEW', 'Review ministry reports'),
 ('10000000-0000-0000-0000-00000000000e', 'REPORT_CHURCH_VIEW', 'View church-level reports'),
 ('10000000-0000-0000-0000-00000000000f', 'BUDGET_REQUEST', 'Prepare budget requests'),
 ('10000000-0000-0000-0000-000000000010', 'BUDGET_APPROVE', 'Approve budgets'),
 ('10000000-0000-0000-0000-000000000011', 'EXPENDITURE_RECORD', 'Record expenditure'),
 ('10000000-0000-0000-0000-000000000012', 'FINANCE_VIEW', 'View financial information'),
 ('10000000-0000-0000-0000-000000000013', 'ATTENDANCE_RECORD', 'Record attendance'),
 ('10000000-0000-0000-0000-000000000014', 'ATTENDANCE_VIEW_INDIVIDUAL', 'View individual attendance'),
 ('10000000-0000-0000-0000-000000000015', 'OUTREACH_SUBMIT', 'Submit outreach and spiritual-development reports'),
 ('10000000-0000-0000-0000-000000000016', 'ANALYTICS_CHURCH', 'View church-wide analytics'),
 ('10000000-0000-0000-0000-000000000017', 'ANALYTICS_MINISTRY', 'View ministry analytics'),
 ('10000000-0000-0000-0000-000000000018', 'EXPORT_DATA', 'Export reports'),
 ('10000000-0000-0000-0000-000000000019', 'FEEDBACK_SUBMIT', 'Submit activity feedback and register interest'),
 ('10000000-0000-0000-0000-00000000001a', 'ANNOUNCEMENT_MANAGE', 'Publish announcements');

--changeset cfap:009-role-permissions
-- ADMIN deliberately gets no FINANCE_VIEW / ATTENDANCE_VIEW_INDIVIDUAL / OUTREACH access.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON
   (r.code = 'SYSTEM_ADMIN' AND p.code IN ('USER_MANAGE','ROLE_MANAGE','SETTINGS_MANAGE','AUDIT_VIEW','MINISTRY_VIEW_ALL','MINISTRY_MANAGE'))
OR (r.code = 'PASTOR' AND p.code IN ('MINISTRY_VIEW_ALL','MINISTRY_MANAGE','OBJECTIVE_CHURCH_MANAGE','ACTIVITY_APPROVE','REPORT_REVIEW','REPORT_CHURCH_VIEW','BUDGET_APPROVE','FINANCE_VIEW','ATTENDANCE_VIEW_INDIVIDUAL','ANALYTICS_CHURCH','EXPORT_DATA','ANNOUNCEMENT_MANAGE'))
OR (r.code = 'MINISTRY_LEADER' AND p.code IN ('OBJECTIVE_MINISTRY_MANAGE','ACTIVITY_PLAN','REPORT_REVIEW','BUDGET_REQUEST','FINANCE_VIEW','ATTENDANCE_VIEW_INDIVIDUAL','OUTREACH_SUBMIT','ANALYTICS_MINISTRY','EXPORT_DATA','ANNOUNCEMENT_MANAGE'))
OR (r.code = 'ACTIVITY_COORDINATOR' AND p.code IN ('ACTIVITY_EXECUTE','REPORT_SUBMIT','EXPENDITURE_RECORD','ATTENDANCE_RECORD','FEEDBACK_SUBMIT'))
OR (r.code = 'MINISTRY_MEMBER' AND p.code IN ('FEEDBACK_SUBMIT'));

--changeset cfap:009-categories
INSERT INTO ministry_categories (id, name, description) VALUES
 ('20000000-0000-0000-0000-000000000001', 'Spiritual Formation', 'Sample category'),
 ('20000000-0000-0000-0000-000000000002', 'Service and Support', 'Sample category'),
 ('20000000-0000-0000-0000-000000000003', 'Outreach and Community', 'Sample category'),
 ('20000000-0000-0000-0000-000000000004', 'Age and Fellowship Groups', 'Sample category');

INSERT INTO activity_categories (id, name) VALUES
 ('30000000-0000-0000-0000-000000000001', 'Worship Service'),
 ('30000000-0000-0000-0000-000000000002', 'Prayer Meeting'),
 ('30000000-0000-0000-0000-000000000003', 'Bible Study'),
 ('30000000-0000-0000-0000-000000000004', 'Training'),
 ('30000000-0000-0000-0000-000000000005', 'Outreach'),
 ('30000000-0000-0000-0000-000000000006', 'Fellowship Event'),
 ('30000000-0000-0000-0000-000000000007', 'Community Project'),
 ('30000000-0000-0000-0000-000000000008', 'Administrative Meeting');

INSERT INTO expense_categories (id, name) VALUES
 ('40000000-0000-0000-0000-000000000001', 'Materials and Supplies'),
 ('40000000-0000-0000-0000-000000000002', 'Transport'),
 ('40000000-0000-0000-0000-000000000003', 'Food and Refreshments'),
 ('40000000-0000-0000-0000-000000000004', 'Venue and Equipment'),
 ('40000000-0000-0000-0000-000000000005', 'Honorarium'),
 ('40000000-0000-0000-0000-000000000006', 'Other');

--changeset cfap:009-sample-ministries
-- Sample, editable records (not fixed system limits). Leaders are assigned later by an admin.
INSERT INTO ministries (id, name, description, status) VALUES
 ('50000000-0000-0000-0000-000000000001', 'Youth', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-000000000002', 'Worship and Praise', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-000000000003', 'Evangelism', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-000000000004', 'Children', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-000000000005', 'Prayer', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-000000000006', 'Women', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-000000000007', 'Men', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-000000000008', 'Discipleship', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-000000000009', 'Ushering', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-00000000000a', 'Media', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-00000000000b', 'Hospitality', 'Sample ministry record', 'ACTIVE'),
 ('50000000-0000-0000-0000-00000000000c', 'Community Outreach', 'Sample ministry record', 'ACTIVE');

--changeset cfap:009-settings
INSERT INTO system_settings (setting_key, setting_value, description, public_setting) VALUES
 ('app.name', 'CFAP MinistryTrack', 'Product name shown in the UI', TRUE),
 ('church.name', 'Christ For All People Ministry', 'Organization name', TRUE),
 ('church.abbreviation', 'CFAP', 'Organization abbreviation', TRUE),
 ('branding.primary_color', '#1E3A8A', 'Primary brand colour', TRUE),
 ('branding.accent_color', '#B7791F', 'Accent brand colour', TRUE),
 ('finance.currency', 'RWF', 'Reporting currency (ISO 4217)', TRUE),
 ('notifications.email_enabled', 'false', 'Send optional email notifications', FALSE),
 ('approval.default_requires_church_approval', 'true', 'Default approval requirement for new activities', FALSE);
