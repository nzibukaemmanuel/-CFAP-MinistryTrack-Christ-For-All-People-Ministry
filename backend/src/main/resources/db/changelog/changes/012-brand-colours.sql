--liquibase formatted sql

--changeset cfap:012-brand-colours
-- Align the default brand colours with the official CFAP seal (navy and gold). Only rows still holding the
-- original defaults are changed, so colours an administrator picked are kept.
UPDATE system_settings SET setting_value = '#1D3461' WHERE setting_key = 'branding.primary_color' AND setting_value = '#1E3A8A';
UPDATE system_settings SET setting_value = '#B8892F' WHERE setting_key = 'branding.accent_color' AND setting_value = '#B7791F';
