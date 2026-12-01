# Audit & Hardening Handoff — Sports Management API

> Created on 2026-12-01 to allow seamless continuation of the codebase audit and hardening work on another machine without losing context.

## 1. Current State on Branch `dev`

All planned roadmap items in `src/main/java/br/gov/quixada/sports/iterations/pending-items.md` and all Critical, Concurrency/Integrity, and Hygiene findings from the codebase audit have been implemented, tested, and committed on `dev`:

- **`05dded2`** — `fix: resolve critical security, cascade flush, and standings comparator bugs`
  - Closed URL-versioning authorization bypass (`ApiVersioningConfig`, `SecurityConfig`), added `flushAutomatically = true` to `MatchRepository` bulk cancels, and replaced intransitive `StandingsService` comparator with transitive mini-table tiebreakers.
- **`b08fce1`** — `fix: harden auth security, domain invariants, and concurrency controls`
  - Added `PESSIMISTIC_WRITE` locks on refresh token rotation, `Category` (`generateSchedule`), and `TeamRegistration` (`AthleteRegistrationService#save`); added `uid` claim + email-change revocation; added `/register` & `/refresh` rate limits + `RefreshTokenCleanupScheduler`; fixed `INACTIVE -> CANCELED`, `TeamRegistration REJECTED` cascade, `COMPLETED` competition guards, and added Flyway `V27`.
- **`5034a3e`** — `fix: harden error handling, validation, bulk deletes, and domain consistency`
  - Hardened `GlobalExceptionHandler`, sort allowlists (`InvalidSortPropertyException`), default/max pagination (`application.yaml`), BCrypt 72 UTF-8 byte validation (`@MaxUtf8Bytes`), bulk JPQL deletes, scheduler startup sync + `America/Fortaleza` zone, match/athlete edge cases, and `compose.yaml`/`application-dev.yaml` hygiene.
- **`b91dab5`** — `fix: add optimistic and pessimistic locks, unique modality names, birthDate checks, and Clock timestamps`
  - Added Flyway `V28` (`db_users.version` `@Version`, `uk_db_modality_name`), atomic `UserRepository#incrementTokenVersionById`, `PESSIMISTIC_WRITE` locks across `Athlete`, `Club`, `Modality`, and `Team`, `birthDate` validation against active registrations, date-aware `ModalityService#deactivate`, and unified `Clock` (`ClockConfig.APP_ZONE`) timestamps.
- **`02302d4`** — `refactor: harden filter registration, standings query, bulk cancellation, and validation hygiene`
  - Disabled duplicate Servlet registration for `JwtAuthenticationFilter`, unified `RefreshTokenService` `401` messages, moved standings match filtering into `MatchRepository`, added `@Positive` on create DTO FKs & filter params, unified `409 Conflict` exceptions in `AthleteRegistrationService`, replaced N+1 `TeamRegistrationService#cancelByCompetition` with bulk JPQL updates, and updated `AGENTS.md`.

### Last Verified Test Run
- **Profile:** `test` (H2 in-memory, `MODE=MySQL`)
- **Result:** `Tests run: 657, Failures: 0, Errors: 0, Skipped: 4`
- **Skipped:** 4 tests in `src/test/java/br/gov/quixada/sports/integration/MySqlFlywayAndConstraintsTest.java` (skipped automatically because local Docker daemon was offline).

---

## 2. Decisions & Guarantees (Do Not Regress)

1. **API Versioning & Security Boundary:**
   - `config/ApiVersioningConfig.java`: strict path regex `^/v[1-9]\d*(/.*)?$` with **no** default version (rejects `/v01`, `/v1.0`, `/vx` via `GlobalExceptionHandler`).
   - `security/config/SecurityConfig.java`: `.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()`, `@EnableMethodSecurity`, `.anyRequest().denyAll()`, and `FilterRegistrationBean<JwtAuthenticationFilter>` disabled (`setEnabled(false)`) so the filter runs only in Spring Security's chain.
2. **JWT, Refresh Tokens & User Concurrency:**
   - `security/jwt/JwtService.java`: tokens carry immutable `uid`, `sub` (email), `ver` (`tokenVersion`), and informational `role`; validated against DB in `JwtAuthenticationFilter` (`uid`, `email`, `tokenVersion`, `status == ACTIVE`).
   - `security/users/User.java` + `UserRepository.java`: `@Version` optimistic locking + `@Modifying(flushAutomatically = true, clearAutomatically = true) incrementTokenVersionById(id)` updating both `tokenVersion` and `version` atomically.
   - `security/jwt/RefreshTokenService.java`: `findByTokenHashForUpdate` (`PESSIMISTIC_WRITE`), token-reuse family revocation + atomic `tokenVersion` bump, uniform `"Invalid or expired refresh token"` `401` message.
3. **Database Migrations & Lock Hierarchy:**
   - **Never edit `V1`..`V28` migrations** (Flyway checksums); add `V29__...` for any new DDL.
   - Acyclic pessimistic lock ordering (`PESSIMISTIC_WRITE`) to prevent deadlocks:
     - `TeamRegistration` -> `Athlete` (`AthleteRegistrationService#save`)
     - `Team` -> `Club` -> `Modality` (`TeamService`)
     - `Category` (`MatchService#generateSchedule`), `RefreshToken` (`RefreshTokenService#rotate`)
   - Avoid `@EntityGraph` on `findByIdForUpdate` methods so MySQL/H2 do not reject outer joins with `FOR UPDATE`.
   - In bulk cancellation (`TeamRegistrationService#cancelByCompetition`), `athleteRegistrationRepository.cancelByCompetition` must execute **before** `repository.cancelByCompetition` because its subquery checks `tr.status in :occupyingStatuses`.
4. **Domain & Timestamp Conventions:**
   - `StandingsService`: transitive global comparator -> mini-table head-to-head tiebreaker on equal groups -> `Collator` (`pt-BR`) -> `registration.getId()`; queried via `MatchRepository#findCompletedWithScoreByCompetitionAndCategory`.
   - `AthleteService#update`: validates `birthDate` edits against `OCCUPY_SLOT` registrations whose competition is neither `COMPLETED` nor `CANCELED`.
   - `Modality`: unique trimmed `name` (`uk_db_modality_name`, `409` via `ModalityAlreadyExistsException`); `deactivate` ignores competitions with `endDate < LocalDate.now(clock)` or `CANCELED`.
   - Creation timestamps (`Athlete`, `TeamRegistration`, `AthleteRegistration`, `ApiError`, `GlobalExceptionHandler`) use the injected `Clock` bean (`ClockConfig.APP_ZONE = America/Fortaleza`) instead of `@CreationTimestamp` or `LocalDateTime.now()`.

---

## 3. Pending Items

### A. Technical / Operational (Recommended Before `main` / Production)

1. **Validate `V27` and `V28` against real MySQL 8.4 (Docker / Testcontainers):**
   - Run with an active Docker daemon:
     ```bash
     ./mvnw -Dtest=MySqlFlywayAndConstraintsTest test
     ```
   - Recommended test expansion in `src/test/java/br/gov/quixada/sports/integration/MySqlFlywayAndConstraintsTest.java`:
     - Verify `V27` conditional uniques (`uk_team_registration_competition_team_active`, `uk_category_competition_age_active`) allow reuse after `CANCELED`/`REJECTED`/`INACTIVE`.
     - Verify `V28` (`db_users.version` optimistic lock conflict and `uk_db_modality_name` unique constraint).
2. **Production startup guard for default `SUPERADMIN` seed password (`V11` / `V17`):**
   - `V11__seed_admin_user.sql` seeds `admin@quixada.gov.br` with a known public password (`admin@123`), promoted to `SUPERADMIN` by `V17__promote_seed_superadmin.sql`.
   - Add an `ApplicationRunner` active only on `@Profile("prod")` (or configurable toggle) that checks `userRepository.findByEmail("admin@quixada.gov.br")`: if found and `passwordEncoder.matches(SEED_PASSWORD, user.getPassword())`, fail startup cleanly with an actionable error directing the operator to `docs/operacao/superadmin-recovery.md` (`superadmin-reset` profile). Add unit tests covering unrotated seed password vs rotated password.

### B. Product / Business Rule Decisions (Optional — Confirm With User First)

1. **Athlete eligibility age reference date:**
   - Currently `AthleteRegistrationService#validateAge` calculates age with `LocalDate.now(clock)` (registration date). Decide whether eligibility should instead be anchored to `competition.getStartDate()` (or Jan 1 / Dec 31 of `competition.getYear()`). Note `AthleteService#update` (`validateBirthDateAgainstActiveRegistrations`) uses the same rule and must stay aligned.
2. **Roster substitution when `APPROVED` and `minAthletes == maxAthletes`:**
   - Currently removing an athlete is blocked at `<= minAthletes`, and adding a replacement first is blocked at `>= maxAthletes`. Decide if a dedicated swap endpoint (`POST .../swap`) or temporary slot semantics are needed.
3. **Match schedule conflict buffer:**
   - `MatchRepository#existsScheduleConflict` currently rejects only exact equal `scheduledAt` timestamps for the same team registration. Decide if a minimum gap (e.g., configurable duration such as 2 hours) should be enforced.
4. **Single round-robin home/away balance (`RoundRobinScheduler`):**
   - For odd team counts `>= 5` in single round-robin, `RoundRobinScheduler` currently yields `3H/1A` vs `1H/3A` split for some teams (double round-robin is symmetric). Decide if single round-robin alternating home/away assignment should be balanced for odd counts.

---

## 4. Environment & Test Commands

- Run full verification (H2 `test` profile, no MySQL needed):
  ```bash
  ./mvnw verify
  ```
- Run real MySQL 8.4 integration test (requires Docker daemon):
  ```bash
  ./mvnw -Dtest=MySqlFlywayAndConstraintsTest test
  ```
- Fallback if forked Surefire hangs in a restricted Windows sandbox:
  - Locate `byte-buddy-agent-*.jar` under `~/.m2/repository/net/bytebuddy/byte-buddy-agent/` and run:
    ```powershell
    $env:MAVEN_OPTS="-javaagent:<path-to-byte-buddy-agent.jar>"
    ./mvnw "-DforkCount=0" "-Dspring.profiles.active=test" test
    ```

---

## 5. Prompt to Resume on the New Machine

Copy and paste this into a new session on the other computer:

> Leia `AGENTS.md`, `src/main/java/br/gov/quixada/sports/iterations/pending-items.md` e `src/main/java/br/gov/quixada/sports/iterations/audit-handoff.md`. Estamos continuando o trabalho de hardening na branch `dev` a partir desse handoff. Verifique os testes existentes (incluindo `MySqlFlywayAndConstraintsTest` se o Docker estiver ativo) e me ajude a decidir/implementar os itens pendentes listados no handoff.
