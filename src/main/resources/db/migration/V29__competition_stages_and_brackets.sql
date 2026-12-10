-- =============================================================================
-- V29__competition_stages_and_brackets.sql
--
-- Introduces composable competition stages (ROUND_ROBIN, GROUP_STAGE, KNOCKOUT),
-- stage groups and team assignments, and evolves db_match to support TBD
-- knockout slots, bracket tree links, penalty shootouts, and resolution types.
-- =============================================================================

create table db_stage (
    id bigint not null auto_increment,
    category_id bigint not null,
    stage_order integer not null,
    name varchar(100) not null,
    type varchar(30) not null,
    format_preset varchar(30) null,
    status varchar(20) not null,
    config_json varchar(4000) null,
    canceled_at datetime(6) null,
    primary key (id),
    constraint fk_stage_category foreign key (category_id) references db_category (id)
) engine=InnoDB default charset=utf8mb4 collate=utf8mb4_0900_ai_ci;

create unique index uk_stage_category_order_active
    on db_stage (
        category_id,
        stage_order,
        (case when status <> 'CANCELED' then 1 else null end)
    );

create index idx_stage_category_status
    on db_stage (category_id, status);

create table db_stage_group (
    id bigint not null auto_increment,
    stage_id bigint not null,
    code varchar(10) not null,
    name varchar(50) not null,
    group_order integer not null,
    primary key (id),
    constraint fk_stage_group_stage foreign key (stage_id) references db_stage (id),
    constraint uk_stage_group_stage_code unique (stage_id, code)
) engine=InnoDB default charset=utf8mb4 collate=utf8mb4_0900_ai_ci;

create table db_stage_group_team (
    id bigint not null auto_increment,
    stage_id bigint not null,
    group_id bigint not null,
    team_registration_id bigint not null,
    seed integer null,
    primary key (id),
    constraint fk_stage_group_team_stage foreign key (stage_id) references db_stage (id),
    constraint fk_stage_group_team_group foreign key (group_id) references db_stage_group (id),
    constraint fk_stage_group_team_reg foreign key (team_registration_id) references db_team_registration (id),
    constraint uk_stage_group_team_stage_reg unique (stage_id, team_registration_id)
) engine=InnoDB default charset=utf8mb4 collate=utf8mb4_0900_ai_ci;

create index idx_stage_group_team_group
    on db_stage_group_team (group_id);

alter table db_match
    modify column home_registration_id bigint null,
    modify column away_registration_id bigint null,
    add column stage_id bigint null,
    add column group_id bigint null,
    add column bracket_position integer null,
    add column is_third_place boolean not null default false,
    add column next_match_id bigint null,
    add column next_match_slot varchar(10) null,
    add column loser_next_match_id bigint null,
    add column loser_next_match_slot varchar(10) null,
    add column home_penalty_goals integer null,
    add column away_penalty_goals integer null,
    add column winner_registration_id bigint null,
    add column resolution_type varchar(30) null,
    add constraint fk_match_stage foreign key (stage_id) references db_stage (id),
    add constraint fk_match_group foreign key (group_id) references db_stage_group (id),
    add constraint fk_match_next_match foreign key (next_match_id) references db_match (id),
    add constraint fk_match_loser_next_match foreign key (loser_next_match_id) references db_match (id),
    add constraint fk_match_winner_registration foreign key (winner_registration_id) references db_team_registration (id);

create index idx_match_stage_round
    on db_match (stage_id, round);

create index idx_match_stage_group
    on db_match (stage_id, group_id);

create index idx_match_next_match
    on db_match (next_match_id);
