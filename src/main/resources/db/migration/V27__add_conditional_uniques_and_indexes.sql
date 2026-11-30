-- =============================================================================
-- V27__add_conditional_uniques_and_indexes.sql
--
-- Adds MySQL 8.4 conditional functional unique indexes for active team
-- registrations and active categories, plus composite indexes for hot queries.
-- =============================================================================

create index idx_team_registration_comp_team_status
    on db_team_registration (competition_id, team_id, status);

create index idx_team_registration_comp_cat_status
    on db_team_registration (competition_id, category_id, status);

create unique index uk_team_registration_competition_team_active
    on db_team_registration (
        competition_id,
        team_id,
        (case when status in ('PENDING', 'APPROVED', 'INACTIVE') then 1 else null end)
    );

create unique index uk_category_competition_age_active
    on db_category (
        competition_id,
        min_age,
        max_age,
        (case when status = 'ACTIVE' then 1 else null end)
    );

create index idx_athlete_registration_athlete_status
    on db_athlete_registration (athlete_id, status);

create index idx_athlete_registration_team_status
    on db_athlete_registration (team_registration_id, status);

create index idx_match_status_round
    on db_match (status, round);

create index idx_match_status_scheduled_at
    on db_match (status, scheduled_at);

create index idx_user_audit_actor_email
    on db_user_audit (actor_email);

create index idx_user_audit_target_email
    on db_user_audit (target_email);

create index idx_user_audit_action
    on db_user_audit (action);

create index idx_refresh_tokens_user_revoked
    on db_refresh_tokens (user_id, revoked_at);

create index idx_refresh_tokens_expires_at
    on db_refresh_tokens (expires_at);
