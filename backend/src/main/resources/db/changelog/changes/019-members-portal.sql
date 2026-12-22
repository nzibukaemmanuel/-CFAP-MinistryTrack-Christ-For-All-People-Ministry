--liquibase formatted sql

--changeset cfap:019-members-portal
-- Content for the public members portal. One table holds both kinds of post (announcements and highlights/testimonies);
-- nothing here is ever deleted: staff archive a post instead.
CREATE TABLE portal_posts (
    id            UUID PRIMARY KEY,
    kind          VARCHAR(20) NOT NULL,
    title         VARCHAR(150) NOT NULL,
    body          VARCHAR(4000) NOT NULL,
    ministry_id   UUID REFERENCES ministries (id),
    activity_id   UUID REFERENCES activities (id),
    live_url      VARCHAR(500),
    live_now      BOOLEAN NOT NULL DEFAULT FALSE,
    status        VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    published_at  TIMESTAMP WITH TIME ZONE,
    expires_at    TIMESTAMP WITH TIME ZONE,
    created_by    UUID NOT NULL REFERENCES users (id),
    published_by  UUID REFERENCES users (id),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_portal_posts_kind CHECK (kind IN ('ANNOUNCEMENT', 'HIGHLIGHT', 'UPDATE', 'LIVE')),
    CONSTRAINT ck_portal_posts_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'))
);
CREATE INDEX ix_portal_posts_kind_status ON portal_posts (kind, status, published_at DESC);

-- Photos, videos and audio (including recordings made in the browser) attached to a post. Removal is recorded, never a hard delete.
CREATE TABLE portal_media (
    id            UUID PRIMARY KEY,
    post_id       UUID NOT NULL REFERENCES portal_posts (id),
    media_type    VARCHAR(10) NOT NULL,
    file_name     VARCHAR(255) NOT NULL,
    content_type  VARCHAR(100) NOT NULL,
    storage_key   VARCHAR(100) NOT NULL,
    size_bytes    BIGINT NOT NULL,
    caption       VARCHAR(300),
    created_by    UUID NOT NULL REFERENCES users (id),
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    removed_at    TIMESTAMP WITH TIME ZONE,
    removed_by    UUID REFERENCES users (id),
    CONSTRAINT ck_portal_media_type CHECK (media_type IN ('IMAGE', 'VIDEO', 'AUDIO'))
);
CREATE INDEX ix_portal_media_post ON portal_media (post_id, created_at);

-- An activity is shown on the public portal only while approved or running, and staff can hide any single event.
ALTER TABLE activities ADD COLUMN portal_visible BOOLEAN NOT NULL DEFAULT TRUE;

INSERT INTO permissions (id, code, description) VALUES ('10000000-0000-0000-0000-00000000001c', 'PORTAL_MANAGE', 'Manage the members portal: announcements, highlights and which events are shown');
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = 'PORTAL_MANAGE' WHERE r.code IN ('SYSTEM_ADMIN', 'PASTOR');
