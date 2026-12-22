--liquibase formatted sql

--changeset cfap:020-portal-events-and-files
-- Staff can post an event (date and place) with photos, videos and files; documents (PDF, Word, Excel, PowerPoint, text) are a new media type.
ALTER TABLE portal_posts ADD COLUMN event_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE portal_posts ADD COLUMN location VARCHAR(200);
ALTER TABLE portal_posts DROP CONSTRAINT ck_portal_posts_kind;
ALTER TABLE portal_posts ADD CONSTRAINT ck_portal_posts_kind CHECK (kind IN ('ANNOUNCEMENT', 'HIGHLIGHT', 'UPDATE', 'LIVE', 'EVENT'));
ALTER TABLE portal_media DROP CONSTRAINT ck_portal_media_type;
ALTER TABLE portal_media ADD CONSTRAINT ck_portal_media_type CHECK (media_type IN ('IMAGE', 'VIDEO', 'AUDIO', 'FILE'));
