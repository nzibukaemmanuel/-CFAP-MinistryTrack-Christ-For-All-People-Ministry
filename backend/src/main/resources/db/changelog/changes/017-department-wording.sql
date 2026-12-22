--liquibase formatted sql

--changeset cfap:017-department-wording
-- The church is one organisation made of departments. Only display text changes; role codes and the API stay the same.
UPDATE roles SET name = 'Department Leader', description = 'Manages an assigned department' WHERE code = 'MINISTRY_LEADER';
UPDATE roles SET name = 'Department Member', description = 'Participates in department activities' WHERE code = 'MINISTRY_MEMBER';
UPDATE roles SET description = 'Oversees all departments' WHERE code = 'PASTOR';
