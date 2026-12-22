--liquibase formatted sql

--changeset cfap:024-member-engagement
-- Public sign-ups for events. Only a name and one way to reach the person are kept, with the time they agreed.
-- Contact details are blanked automatically 30 days after the event; the head-count stays.
CREATE TABLE event_rsvps (
    id                UUID PRIMARY KEY,
    activity_id       UUID REFERENCES activities (id),
    post_id           UUID REFERENCES portal_posts (id),
    name              VARCHAR(100) NOT NULL,
    contact           VARCHAR(160) NOT NULL,
    guests            INT NOT NULL DEFAULT 1,
    consent_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    contact_purged_at TIMESTAMP WITH TIME ZONE,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_rsvp_target CHECK (activity_id IS NOT NULL OR post_id IS NOT NULL),
    CONSTRAINT ck_rsvp_guests CHECK (guests BETWEEN 1 AND 10)
);
CREATE INDEX ix_rsvp_activity ON event_rsvps (activity_id);
CREATE INDEX ix_rsvp_post ON event_rsvps (post_id);

-- Prayer requests from the public portal. Only people with PRAYER_MANAGE can read them.
CREATE TABLE prayer_requests (
    id          UUID PRIMARY KEY,
    name        VARCHAR(100),
    contact     VARCHAR(160),
    request     VARCHAR(2000) NOT NULL,
    status      VARCHAR(20) NOT NULL DEFAULT 'NEW',
    note        VARCHAR(500),
    handled_by  UUID REFERENCES users (id),
    handled_at  TIMESTAMP WITH TIME ZONE,
    consent_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_prayer_status CHECK (status IN ('NEW', 'PRAYING', 'FOLLOWED_UP', 'CLOSED'))
);
CREATE INDEX ix_prayer_status ON prayer_requests (status, created_at DESC);

INSERT INTO permissions (id, code, description) VALUES ('10000000-0000-0000-0000-00000000001e', 'PRAYER_MANAGE', 'Read and follow up prayer requests from the public portal');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = 'PRAYER_MANAGE' WHERE r.code IN ('SYSTEM_ADMIN', 'PASTOR');

-- Member self-registration waits for an administrator. NULL means an ordinary account.
ALTER TABLE users ADD COLUMN registration_status VARCHAR(20);

-- Sermons: a post kind with a series and a speaker, so they can be browsed.
ALTER TABLE portal_posts ADD COLUMN series VARCHAR(120);
ALTER TABLE portal_posts ADD COLUMN speaker VARCHAR(120);
ALTER TABLE portal_posts DROP CONSTRAINT ck_portal_posts_kind;
ALTER TABLE portal_posts ADD CONSTRAINT ck_portal_posts_kind CHECK (kind IN ('ANNOUNCEMENT', 'HIGHLIGHT', 'UPDATE', 'LIVE', 'EVENT', 'SERMON'));

-- "Visit us" details for the portal home page. Empty until the administrator fills them in on the Settings page.
INSERT INTO system_settings (setting_key, setting_value, description, public_setting) VALUES
 ('church.address', '', 'Address shown on the portal home page', TRUE),
 ('church.service_times', '', 'Service times shown on the portal home page', TRUE),
 ('church.map_url', '', 'Link to the church location on a map (https)', TRUE),
 ('church.phone', '', 'Contact phone shown on the portal home page', TRUE);
