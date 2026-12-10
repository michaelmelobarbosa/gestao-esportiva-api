package br.gov.quixada.sports.match;

import br.gov.quixada.sports.stage.StageType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface MatchRepository extends JpaRepository<Match, Long> {

    @Override
    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "homeRegistration.competition", "awayRegistration.competition",
            "homeRegistration.category", "awayRegistration.category",
            "stage", "stage.category", "stage.category.competition",
            "group", "winnerRegistration", "nextMatch"})
    Page<Match> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "homeRegistration.competition", "awayRegistration.competition",
            "homeRegistration.category", "awayRegistration.category",
            "stage", "stage.category", "stage.category.competition",
            "group", "winnerRegistration", "nextMatch"})
    Page<Match> findByStatus(MatchStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "homeRegistration.competition", "awayRegistration.competition",
            "homeRegistration.category", "awayRegistration.category",
            "stage", "stage.category", "stage.category.competition",
            "group", "winnerRegistration", "nextMatch"})
    @Query("""
            select p from Match p
            left join p.stage s
            left join s.category sc
            left join p.homeRegistration hr
            where coalesce(sc.competition.id, hr.competition.id) = :competitionId
              and coalesce(sc.id, hr.category.id) = :categoryId
            """)
    Page<Match> findByCompetitionAndCategory(@Param("competitionId") Long competitionId,
                                             @Param("categoryId") Long categoryId,
                                             Pageable pageable);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "homeRegistration.competition", "awayRegistration.competition",
            "homeRegistration.category", "awayRegistration.category",
            "stage", "stage.category", "stage.category.competition",
            "group", "winnerRegistration", "nextMatch"})
    @Query("""
            select p from Match p
            left join p.stage s
            left join s.category sc
            left join p.homeRegistration hr
            where coalesce(sc.competition.id, hr.competition.id) = :competitionId
              and coalesce(sc.id, hr.category.id) = :categoryId
              and p.status = :status
            """)
    Page<Match> findByCompetitionAndCategoryAndStatus(@Param("competitionId") Long competitionId,
                                                      @Param("categoryId") Long categoryId,
                                                      @Param("status") MatchStatus status,
                                                      Pageable pageable);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "homeRegistration.competition", "awayRegistration.competition",
            "homeRegistration.category", "awayRegistration.category",
            "stage", "stage.category", "stage.category.competition",
            "group", "winnerRegistration", "nextMatch"})
    @Query("""
            select p from Match p
            left join p.stage s
            left join s.category sc
            left join p.homeRegistration hr
            where coalesce(sc.competition.id, hr.competition.id) = :competitionId
              and coalesce(sc.id, hr.category.id) = :categoryId
            """)
    List<Match> findByCompetitionAndCategory(@Param("competitionId") Long competitionId,
                                             @Param("categoryId") Long categoryId);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "stage"})
    @Query("""
            select p from Match p
            left join p.stage s
            left join s.category sc
            left join p.homeRegistration hr
            where coalesce(sc.competition.id, hr.competition.id) = :competitionId
              and coalesce(sc.id, hr.category.id) = :categoryId
              and (s is null or s.type <> :knockoutType)
              and p.status = :status
              and p.homeGoals is not null
              and p.awayGoals is not null
            """)
    List<Match> findCompletedNonKnockoutWithScoreByCompetitionAndCategory(
            @Param("competitionId") Long competitionId,
            @Param("categoryId") Long categoryId,
            @Param("status") MatchStatus status,
            @Param("knockoutType") StageType knockoutType);

    default List<Match> findCompletedWithScoreByCompetitionAndCategory(Long competitionId,
                                                                       Long categoryId,
                                                                       MatchStatus status) {
        return findCompletedNonKnockoutWithScoreByCompetitionAndCategory(
                competitionId, categoryId, status, StageType.KNOCKOUT);
    }

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "homeRegistration.competition", "awayRegistration.competition",
            "homeRegistration.category", "awayRegistration.category",
            "stage", "stage.category", "stage.category.competition",
            "group", "winnerRegistration", "nextMatch"})
    @Query("""
            select p from Match p
            left join p.stage s
            left join s.category sc
            left join p.homeRegistration hr
            left join p.group g
            where (:competitionId is null or coalesce(sc.competition.id, hr.competition.id) = :competitionId)
              and (:categoryId is null or coalesce(sc.id, hr.category.id) = :categoryId)
              and (:stageId is null or s.id = :stageId)
              and (:groupId is null or g.id = :groupId)
              and (:status is null or p.status = :status)
            """)
    Page<Match> search(@Param("competitionId") Long competitionId,
                       @Param("categoryId") Long categoryId,
                       @Param("stageId") Long stageId,
                       @Param("groupId") Long groupId,
                       @Param("status") MatchStatus status,
                       Pageable pageable);

    default Page<Match> search(Long competitionId,
                               Long categoryId,
                               MatchStatus status,
                               Pageable pageable) {
        return search(competitionId, categoryId, null, null, status, pageable);
    }

    @Override
    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "homeRegistration.competition", "awayRegistration.competition",
            "homeRegistration.category", "awayRegistration.category",
            "stage", "stage.category", "stage.category.competition",
            "group", "winnerRegistration", "nextMatch", "loserNextMatch"})
    Optional<Match> findById(Long id);

    @Query("""
            select (count(p) > 0) from Match p
            where p.id <> :ignoredId
              and p.round = :round
              and p.status <> :canceled
              and p.stage is null
              and ((p.homeRegistration.id = :home and p.awayRegistration.id = :away)
                or (p.homeRegistration.id = :away and p.awayRegistration.id = :home))
            """)
    boolean existsMatchupInRound(@Param("home") Long homeId,
                                 @Param("away") Long awayId,
                                 @Param("round") Integer round,
                                 @Param("ignoredId") Long ignoredId,
                                 @Param("canceled") MatchStatus canceled);

    @Query("""
            select (count(p) > 0) from Match p
            where p.id <> :ignoredId
              and p.round = :round
              and p.status <> :canceled
              and p.stage.id = :stageId
              and ((p.homeRegistration.id = :home and p.awayRegistration.id = :away)
                or (p.homeRegistration.id = :away and p.awayRegistration.id = :home))
            """)
    boolean existsMatchupInRoundForStage(@Param("home") Long homeId,
                                         @Param("away") Long awayId,
                                         @Param("round") Integer round,
                                         @Param("stageId") Long stageId,
                                         @Param("ignoredId") Long ignoredId,
                                         @Param("canceled") MatchStatus canceled);

    @Query("""
            select (count(p) > 0) from Match p
            where p.id <> :ignoredId
              and p.status <> :canceled
              and p.scheduledAt = :scheduledAt
              and (p.homeRegistration.id in :registrationIds or p.awayRegistration.id in :registrationIds)
            """)
    boolean existsScheduleConflict(@Param("registrationIds") Collection<Long> registrationIds,
                                   @Param("scheduledAt") LocalDateTime scheduledAt,
                                   @Param("ignoredId") Long ignoredId,
                                   @Param("canceled") MatchStatus canceled);

    @Query("""
            select (count(p) > 0) from Match p
            where p.id <> :ignoredId
              and p.round = :round
              and p.status <> :canceled
              and p.stage is null
              and (p.homeRegistration.id in :registrationIds or p.awayRegistration.id in :registrationIds)
            """)
    boolean existsTeamInRound(@Param("registrationIds") Collection<Long> registrationIds,
                              @Param("round") Integer round,
                              @Param("ignoredId") Long ignoredId,
                              @Param("canceled") MatchStatus canceled);

    @Query("""
            select (count(p) > 0) from Match p
            where p.id <> :ignoredId
              and p.round = :round
              and p.status <> :canceled
              and p.stage.id = :stageId
              and (p.homeRegistration.id in :registrationIds or p.awayRegistration.id in :registrationIds)
            """)
    boolean existsTeamInRoundForStage(@Param("registrationIds") Collection<Long> registrationIds,
                                      @Param("round") Integer round,
                                      @Param("stageId") Long stageId,
                                      @Param("ignoredId") Long ignoredId,
                                      @Param("canceled") MatchStatus canceled);

    @Query("""
            select (count(p) > 0) from Match p
            left join p.stage s
            left join s.category sc
            left join p.homeRegistration hr
            where coalesce(sc.competition.id, hr.competition.id) = :competitionId
              and coalesce(sc.id, hr.category.id) = :categoryId
              and p.status <> :canceled
            """)
    boolean existsActiveByCompetitionAndCategory(@Param("competitionId") Long competitionId,
                                                 @Param("categoryId") Long categoryId,
                                                 @Param("canceled") MatchStatus canceled);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Match p set p.status = :canceled, p.canceledAt = :canceledAt
            where p.status in :statuses
              and (
                p.stage.id in (select s.id from Stage s where s.category.competition.id = :competitionId)
                or p.homeRegistration.id in (select tr.id from TeamRegistration tr where tr.competition.id = :competitionId)
                or p.awayRegistration.id in (select tr.id from TeamRegistration tr where tr.competition.id = :competitionId)
              )
            """)
    int cancelByCompetition(@Param("competitionId") Long competitionId,
                            @Param("statuses") Collection<MatchStatus> statuses,
                            @Param("canceled") MatchStatus canceled,
                            @Param("canceledAt") LocalDateTime canceledAt);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Match p set p.status = :canceled, p.canceledAt = :canceledAt
            where p.status in :statuses
              and (p.homeRegistration.id = :registrationId or p.awayRegistration.id = :registrationId)
            """)
    int cancelByRegistration(@Param("registrationId") Long registrationId,
                             @Param("statuses") Collection<MatchStatus> statuses,
                             @Param("canceled") MatchStatus canceled,
                             @Param("canceledAt") LocalDateTime canceledAt);

    @Query("""
            select (count(p) > 0) from Match p
            left join p.stage s
            left join s.category sc
            left join p.homeRegistration hr
            left join p.awayRegistration ar
            where (sc.competition.id = :competitionId
                or hr.competition.id = :competitionId
                or ar.competition.id = :competitionId)
              and p.status <> :canceled
              and p.scheduledAt is not null
              and (p.scheduledAt < :startDateTime or p.scheduledAt >= :endExclusiveDateTime)
            """)
    boolean existsNonCanceledMatchOutsidePeriod(@Param("competitionId") Long competitionId,
                                                @Param("canceled") MatchStatus canceled,
                                                @Param("startDateTime") LocalDateTime startDateTime,
                                                @Param("endExclusiveDateTime") LocalDateTime endExclusiveDateTime);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "stage", "stage.category", "stage.category.competition",
            "group", "winnerRegistration", "nextMatch", "loserNextMatch"})
    List<Match> findByStageIdOrderByRoundAscBracketPositionAscIdAsc(Long stageId);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "stage", "group", "winnerRegistration", "nextMatch", "loserNextMatch"})
    List<Match> findByStageIdAndRoundOrderByBracketPositionAscIdAsc(Long stageId, Integer round);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team"})
    List<Match> findByStageIdAndGroupIdAndStatus(Long stageId, Long groupId, MatchStatus status);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team"})
    List<Match> findByStageIdAndStatus(Long stageId, MatchStatus status);

    boolean existsByStageIdAndStatusNot(Long stageId, MatchStatus canceled);

    boolean existsByStageIdAndStatusIn(Long stageId, Collection<MatchStatus> statuses);

    long countByStageIdAndStatusIn(Long stageId, Collection<MatchStatus> statuses);

    @EntityGraph(attributePaths = {
            "homeRegistration", "awayRegistration",
            "homeRegistration.team", "awayRegistration.team",
            "stage", "stage.category", "stage.category.competition",
            "winnerRegistration", "nextMatch", "loserNextMatch"})
    @Query("""
            select p from Match p
            join p.stage s
            where s.type = :knockoutType
              and p.status in :statuses
              and (p.homeRegistration.id = :registrationId or p.awayRegistration.id = :registrationId)
            order by p.round asc, p.id asc
            """)
    List<Match> findCancelableKnockoutByRegistration(@Param("registrationId") Long registrationId,
                                                     @Param("statuses") Collection<MatchStatus> statuses,
                                                     @Param("knockoutType") StageType knockoutType);

    @EntityGraph(attributePaths = {"stage", "stage.category", "stage.category.competition"})
    @Query("""
            select p from Match p
            join p.stage s
            where s.type = :groupStageType
              and p.status in :statuses
              and (p.homeRegistration.id = :registrationId or p.awayRegistration.id = :registrationId)
            """)
    List<Match> findActiveGroupMatchesByRegistration(@Param("registrationId") Long registrationId,
                                                     @Param("statuses") Collection<MatchStatus> statuses,
                                                     @Param("groupStageType") StageType groupStageType);
}
