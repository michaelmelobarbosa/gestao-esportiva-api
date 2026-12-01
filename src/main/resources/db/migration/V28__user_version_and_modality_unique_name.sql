-- =============================================================================
-- V28__user_version_and_modality_unique_name.sql
--
-- Adds optimistic locking version column on db_users and enforces unique
-- modality names on db_modality.
-- =============================================================================

alter table db_users
    add column version bigint not null default 0;

alter table db_modality
    add constraint uk_db_modality_name unique (name);
