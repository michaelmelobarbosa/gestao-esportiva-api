package br.gov.quixada.sports.registration;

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
public interface AthleteRegistrationRepository extends JpaRepository<AthleteRegistration, Long> {

    @Override
    @EntityGraph(attributePaths = {"athlete", "teamRegistration"})
    Page<AthleteRegistration> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {"athlete", "teamRegistration"})
    Page<AthleteRegistration> findByTeamRegistrationId(Long teamRegistrationId, Pageable pageable);

    @EntityGraph(attributePaths = {"athlete", "teamRegistration"})
    Page<AthleteRegistration> findByStatus(RegistrationStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"athlete", "teamRegistration"})
    Page<AthleteRegistration> findByTeamRegistrationIdAndStatus(Long teamRegistrationId, RegistrationStatus status,
                                                           Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"athlete", "teamRegistration"})
    Optional<AthleteRegistration> findById(Long id);

    List<AthleteRegistration> findByTeamRegistrationId(Long teamRegistrationId);

    @EntityGraph(attributePaths = {"teamRegistration", "teamRegistration.category", "teamRegistration.competition"})
    List<AthleteRegistration> findByAthleteIdAndStatusIn(Long athleteId, Collection<RegistrationStatus> statuses);

    boolean existsByAthleteIdAndStatusIn(Long athleteId, Collection<RegistrationStatus> statuses);

    /**
     * Physically removes the athlete's registrations with the given statuses. Used by
     * hard delete, which only removes registrations that already free a slot (CANCELED/REJECTED).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AthleteRegistration ar where ar.athlete.id = :athleteId and ar.status in :statuses")
    int deleteByAthleteIdAndStatusIn(@Param("athleteId") Long athleteId,
                                     @Param("statuses") Collection<RegistrationStatus> statuses);

    boolean existsByTeamRegistrationIdAndAthleteIdAndStatusIn(Long teamRegistrationId, Long athleteId,
                                                            Collection<RegistrationStatus> statuses);

    long countByTeamRegistrationIdAndStatusIn(Long teamRegistrationId, Collection<RegistrationStatus> statuses);

    boolean existsByTeamRegistrationIdAndJerseyNumberAndStatusIn(Long teamRegistrationId, String jerseyNumber,
                                                                Collection<RegistrationStatus> statuses);

    boolean existsByTeamRegistrationCompetitionIdAndAthleteIdAndStatusIn(Long competitionId, Long athleteId,
                                                                      Collection<RegistrationStatus> statuses);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update AthleteRegistration ar
            set ar.status = :canceled, ar.canceledAt = :canceledAt
            where ar.teamRegistration.id in (
                select tr.id from TeamRegistration tr
                where tr.competition.id = :competitionId
                  and tr.status in :occupyingStatuses
            )
              and ar.status in :occupyingStatuses
            """)
    int cancelByCompetition(@Param("competitionId") Long competitionId,
                            @Param("occupyingStatuses") Collection<RegistrationStatus> occupyingStatuses,
                            @Param("canceled") RegistrationStatus canceled,
                            @Param("canceledAt") LocalDateTime canceledAt);

    boolean existsByTeamRegistrationIdAndAthleteIdAndIdNotAndStatusIn(Long teamRegistrationId, Long athleteId, Long id,
                                                                   Collection<RegistrationStatus> statuses);

    boolean existsByTeamRegistrationIdAndJerseyNumberAndIdNotAndStatusIn(Long teamRegistrationId, String jerseyNumber,
                                                                       Long id, Collection<RegistrationStatus> statuses);

    boolean existsByTeamRegistrationCompetitionIdAndAthleteIdAndIdNotAndStatusIn(Long competitionId, Long athleteId,
                                                                             Long id,
                                                                             Collection<RegistrationStatus> statuses);
}
