package br.gov.quixada.sports.match;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryRepository;
import br.gov.quixada.sports.category.CategoryStatus;
import br.gov.quixada.sports.category.exception.CategoryNotFoundException;
import br.gov.quixada.sports.category.exception.InactiveCategoryException;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.competition.exception.CompetitionNotEditableException;
import br.gov.quixada.sports.competition.exception.CompetitionNotFoundException;
import br.gov.quixada.sports.match.dto.MatchAdministrativeDecisionRequest;
import br.gov.quixada.sports.match.dto.MatchCreateRequest;
import br.gov.quixada.sports.match.dto.MatchResultRequest;
import br.gov.quixada.sports.match.dto.MatchScheduleGenerateRequest;
import br.gov.quixada.sports.match.dto.MatchUpdateRequest;
import br.gov.quixada.sports.match.exception.InvalidMatchException;
import br.gov.quixada.sports.match.exception.MatchNotFoundException;
import br.gov.quixada.sports.match.exception.MatchScheduleAlreadyExistsException;
import br.gov.quixada.sports.match.exception.MatchStatusTransitionException;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.registration.TeamRegistrationRepository;
import br.gov.quixada.sports.registration.exception.TeamRegistrationNotFoundException;
import br.gov.quixada.sports.stage.FormatPreset;
import br.gov.quixada.sports.stage.Stage;
import br.gov.quixada.sports.stage.StageBlueprintCodec;
import br.gov.quixada.sports.stage.StageConfig;
import br.gov.quixada.sports.stage.StageProgressionService;
import br.gov.quixada.sports.stage.StageRepository;
import br.gov.quixada.sports.stage.StageStatus;
import br.gov.quixada.sports.stage.StageType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class MatchService {

    private static final List<MatchStatus> CANCELABLE_STATUSES =
            List.of(MatchStatus.SCHEDULED, MatchStatus.IN_PROGRESS);
    private static final List<StageStatus> CANCELABLE_STAGE_STATUSES =
            List.of(StageStatus.DRAFT, StageStatus.IN_PROGRESS);

    private final MatchRepository repository;
    private final TeamRegistrationRepository teamRegistrationRepository;
    private final CompetitionRepository competitionRepository;
    private final CategoryRepository categoryRepository;
    private final RoundRobinScheduler roundRobinScheduler;
    private final StageRepository stageRepository;
    private final StageBlueprintCodec stageBlueprintCodec;
    private final StageProgressionService stageProgressionService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<Match> findAll(Long competitionId, Long categoryId, MatchStatus status, Pageable pageable) {
        return repository.search(competitionId, categoryId, status, pageable);
    }

    @Transactional(readOnly = true)
    public Page<Match> findAll(Long competitionId,
                               Long categoryId,
                               Long stageId,
                               Long groupId,
                               MatchStatus status,
                               Pageable pageable) {
        if (stageId == null && groupId == null) {
            return repository.search(competitionId, categoryId, status, pageable);
        }
        return repository.search(competitionId, categoryId, stageId, groupId, status, pageable);
    }

    @Transactional(readOnly = true)
    public Match findByIdOrThrowNotFound(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new MatchNotFoundException("Match not found"));
    }

    @Transactional
    public Match create(MatchCreateRequest request) {
        var home = findRegistration(request.homeRegistrationId());
        var away = findRegistration(request.awayRegistrationId());
        validateMatchData(request.round(), request.scheduledAt(), home, away, null, -1L);

        var initialStatus = home.getCompetition().calculateStatus(LocalDate.now(clock))
                == CompetitionStatus.CANCELED
                ? MatchStatus.CANCELED
                : MatchStatus.SCHEDULED;

        var match = Match.builder()
                .round(request.round())
                .scheduledAt(request.scheduledAt())
                .venue(request.venue())
                .notes(request.notes())
                .homeRegistration(home)
                .awayRegistration(away)
                .build();
        match.changeStatus(initialStatus, LocalDateTime.now(clock));
        return repository.save(match);
    }

    @Transactional
    public Match update(Long id, MatchUpdateRequest request) {
        var match = findByIdOrThrowNotFound(id);
        if (match.getStatus() != MatchStatus.SCHEDULED) {
            throw new InvalidMatchException("Only matches with SCHEDULED status can be edited");
        }

        var home = findRegistration(request.homeRegistrationId());
        var away = findRegistration(request.awayRegistrationId());
        Long stageId = match.getStage() != null ? match.getStage().getId() : null;
        validateMatchData(request.round(), request.scheduledAt(), home, away, stageId, id);

        Category existingCategory = match.resolveCategory();
        Competition existingCompetition = match.resolveCompetition();
        if (existingCompetition != null && existingCategory != null) {
            if (!home.getCompetition().getId().equals(existingCompetition.getId())
                    || !home.getCategory().getId().equals(existingCategory.getId())) {
                throw new InvalidMatchException("Cannot move a match to another competition or category");
            }
        }
        if (home.getCompetition().calculateStatus(LocalDate.now(clock)) == CompetitionStatus.CANCELED) {
            throw new CompetitionNotEditableException("Cannot edit a match in a canceled competition");
        }

        match.updateDetails(request.round(), request.scheduledAt(), request.venue(), home, away);
        return match;
    }

    @Transactional
    public Match changeStatus(Long id, MatchStatus status) {
        var match = findByIdOrThrowNotFound(id);

        if (!match.getStatus().canTransitionTo(status)) {
            throw new MatchStatusTransitionException(
                    "Invalid status transition: " + match.getStatus() + " -> " + status);
        }
        if (match.getStatus() == status) {
            return match;
        }
        if (status == MatchStatus.COMPLETED) {
            throw new InvalidMatchException("Use the result endpoint to finish the match");
        }
        if (status == MatchStatus.IN_PROGRESS) {
            if (match.getHomeRegistration() == null || match.getAwayRegistration() == null) {
                throw new InvalidMatchException("Both teams must be defined before starting the match");
            }
            if (match.getScheduledAt() == null) {
                throw new InvalidMatchException("Match must have a scheduled date and time before starting");
            }
        }

        match.changeStatus(status, LocalDateTime.now(clock));
        return match;
    }

    @Transactional
    public List<Match> generateSchedule(Long competitionId, Long categoryId, MatchScheduleGenerateRequest request) {
        Competition competition = competitionRepository.findById(competitionId)
                .orElseThrow(() -> new CompetitionNotFoundException("Competition not found"));
        Category category = categoryRepository.findByIdForUpdate(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException("Category not found"));

        if (!category.getCompetition().getId().equals(competition.getId())) {
            throw new InvalidMatchException("Category does not belong to the informed competition");
        }

        CompetitionStatus competitionStatus = competition.calculateStatus(LocalDate.now(clock));
        if (competitionStatus == CompetitionStatus.CANCELED || competitionStatus == CompetitionStatus.COMPLETED) {
            throw new CompetitionNotEditableException(
                    "A canceled or completed competition does not allow generating matches");
        }
        if (category.getStatus() != null && category.getStatus() != CategoryStatus.ACTIVE) {
            throw new InactiveCategoryException("Category is inactive and cannot generate matches");
        }

        if (repository.existsActiveByCompetitionAndCategory(competitionId, categoryId, MatchStatus.CANCELED)
                || stageRepository.existsByCategoryIdAndStatusNot(categoryId, StageStatus.CANCELED)) {
            throw new MatchScheduleAlreadyExistsException(
                    "Active matches already exist for this competition and category");
        }

        List<TeamRegistration> approved = teamRegistrationRepository
                .findByCompetitionIdAndCategoryIdAndStatus(competitionId, categoryId, RegistrationStatus.APPROVED);

        MatchScheduleGenerateRequest effectiveRequest = request != null
                ? request
                : new MatchScheduleGenerateRequest(false, null, null, null);

        List<RoundRobinScheduler.ScheduledPairing> pairings =
                roundRobinScheduler.generate(approved, effectiveRequest.doubleRoundRobin());

        LocalDateTime firstRoundAt = effectiveRequest.firstRoundAt();
        int daysStep = effectiveRequest.daysBetweenRounds() != null ? effectiveRequest.daysBetweenRounds() : 7;
        String venue = (effectiveRequest.defaultVenue() == null || effectiveRequest.defaultVenue().isBlank())
                ? null
                : effectiveRequest.defaultVenue().trim();

        Stage stage = stageRepository.save(Stage.builder()
                .category(category)
                .stageOrder(1)
                .name("Round-Robin League")
                .type(StageType.ROUND_ROBIN)
                .formatPreset(FormatPreset.ROUND_ROBIN)
                .status(StageStatus.IN_PROGRESS)
                .configJson(stageBlueprintCodec.serialize(StageConfig.roundRobin(effectiveRequest.doubleRoundRobin())))
                .build());

        List<Match> matches = new ArrayList<>(pairings.size());
        for (RoundRobinScheduler.ScheduledPairing pairing : pairings) {
            LocalDateTime matchTime = null;
            if (firstRoundAt != null) {
                try {
                    long offsetDays = Math.multiplyExact((long) (pairing.round() - 1), (long) daysStep);
                    matchTime = firstRoundAt.plusDays(offsetDays);
                } catch (DateTimeException | ArithmeticException ex) {
                    throw new InvalidMatchException("Generated schedule exceeds the competition period");
                }
                LocalDate matchDate = matchTime.toLocalDate();
                if (matchDate.isBefore(competition.getStartDate()) || matchDate.isAfter(competition.getEndDate())) {
                    throw new InvalidMatchException("Generated schedule exceeds the competition period");
                }
            }
            matches.add(Match.builder()
                    .stage(stage)
                    .round(pairing.round())
                    .scheduledAt(matchTime)
                    .venue(venue)
                    .status(MatchStatus.SCHEDULED)
                    .homeRegistration(pairing.home())
                    .awayRegistration(pairing.away())
                    .build());
        }

        return repository.saveAll(matches);
    }

    /**
     * Free-form communication field: can be set, changed, or cleared in any
     * status, without business checks.
     */
    @Transactional
    public Match updateNotes(Long id, String notes) {
        Match match = findByIdOrThrowNotFound(id);
        match.updateNotes(notes);
        return match;
    }

    @Transactional
    public Match recordResult(Long id, MatchResultRequest request) {
        var match = findByIdOrThrowNotFound(id);
        if (match.getStatus() != MatchStatus.IN_PROGRESS) {
            throw new InvalidMatchException("Results can only be recorded for an IN_PROGRESS match");
        }

        if (request.walkoverWinnerRegistrationId() != null) {
            recordWalkoverResult(match, request);
        } else {
            recordStandardOrPenaltyResult(match, request);
        }

        stageProgressionService.onMatchCompleted(match);
        return match;
    }

    @Transactional
    public Match applyAdministrativeDecision(Long id, MatchAdministrativeDecisionRequest request) {
        var match = findByIdOrThrowNotFound(id);
        return stageProgressionService.applyAdministrativeDecision(match, request);
    }

    @Transactional(readOnly = true)
    public boolean hasScheduledMatchOutsidePeriod(Long competitionId, LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) {
            return false;
        }
        return repository.existsNonCanceledMatchOutsidePeriod(
                competitionId,
                MatchStatus.CANCELED,
                startDate.atStartOfDay(),
                endDate.plusDays(1).atStartOfDay());
    }

    @Transactional
    public void cancelByCompetition(Long competitionId) {
        LocalDateTime now = LocalDateTime.now(clock);
        repository.cancelByCompetition(competitionId, CANCELABLE_STATUSES, MatchStatus.CANCELED, now);
        stageRepository.cancelByCompetition(competitionId, CANCELABLE_STAGE_STATUSES, StageStatus.CANCELED, now);
    }

    @Transactional
    public void cancelByRegistration(Long registrationId) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Stage> affectedGroupStages = stageProgressionService
                .handleKnockoutWithdrawalsAndFindAffectedGroupStages(registrationId, now);
        repository.cancelByRegistration(registrationId, CANCELABLE_STATUSES, MatchStatus.CANCELED, now);
        stageProgressionService.checkCompletionForStages(affectedGroupStages);
    }

    private void recordWalkoverResult(Match match, MatchResultRequest request) {
        if (match.getHomeRegistration() == null || match.getAwayRegistration() == null) {
            throw new InvalidMatchException("Both teams must be defined to record a walkover");
        }
        if (request.homePenaltyGoals() != null || request.awayPenaltyGoals() != null) {
            throw new InvalidMatchException("Penalty shootout goals are not allowed on a walkover");
        }
        if ((request.homeGoals() == null) != (request.awayGoals() == null)) {
            throw new InvalidMatchException("Both home and away goals must be provided together");
        }

        Long winnerId = request.walkoverWinnerRegistrationId();
        TeamRegistration home = match.getHomeRegistration();
        TeamRegistration away = match.getAwayRegistration();
        TeamRegistration winner;
        boolean homeWins;
        if (Objects.equals(home.getId(), winnerId)) {
            winner = home;
            homeWins = true;
        } else if (Objects.equals(away.getId(), winnerId)) {
            winner = away;
            homeWins = false;
        } else {
            throw new InvalidMatchException("Walkover winner registration does not belong to this match");
        }

        int homeGoals = request.homeGoals() != null ? request.homeGoals() : (homeWins ? 3 : 0);
        int awayGoals = request.awayGoals() != null ? request.awayGoals() : (homeWins ? 0 : 3);
        if (homeGoals < 0 || awayGoals < 0) {
            throw new InvalidMatchException("Goals cannot be null or negative");
        }
        if (request.notes() != null) {
            match.updateNotes(request.notes());
        }
        match.recordResult(homeGoals, awayGoals, null, null, winner, MatchResolutionType.WALKOVER);
    }

    private void recordStandardOrPenaltyResult(Match match, MatchResultRequest request) {
        Integer homeGoals = request.homeGoals();
        Integer awayGoals = request.awayGoals();
        if (homeGoals == null || awayGoals == null || homeGoals < 0 || awayGoals < 0) {
            throw new InvalidMatchException("Goals cannot be null or negative");
        }

        Integer homePen = request.homePenaltyGoals();
        Integer awayPen = request.awayPenaltyGoals();
        if ((homePen == null) != (awayPen == null)) {
            throw new InvalidMatchException("Both home and away penalty goals must be provided together");
        }

        if (!match.isKnockout() && homePen != null) {
            throw new InvalidMatchException("Penalty shootout goals are only allowed in knockout matches");
        }

        TeamRegistration winner = null;
        MatchResolutionType resolutionType = MatchResolutionType.REGULAR_TIME;

        if (match.isKnockout()) {
            if (homeGoals.equals(awayGoals)) {
                if (homePen == null || awayPen == null || homePen.equals(awayPen)) {
                    throw new InvalidMatchException(
                            "Knockout match tied in regular time requires a non-tied penalty shootout");
                }
                winner = homePen > awayPen ? match.getHomeRegistration() : match.getAwayRegistration();
                resolutionType = MatchResolutionType.PENALTIES;
            } else {
                if (homePen != null) {
                    throw new InvalidMatchException(
                            "Penalty shootout goals are only allowed when regular time ends in a draw");
                }
                winner = homeGoals > awayGoals ? match.getHomeRegistration() : match.getAwayRegistration();
            }
        } else {
            if (homeGoals > awayGoals) {
                winner = match.getHomeRegistration();
            } else if (awayGoals > homeGoals) {
                winner = match.getAwayRegistration();
            }
        }

        if (request.notes() != null) {
            match.updateNotes(request.notes());
        }
        match.recordResult(homeGoals, awayGoals, homePen, awayPen, winner, resolutionType);
    }

    private void validateMatchData(Integer round,
                                   LocalDateTime scheduledAt,
                                   TeamRegistration home,
                                   TeamRegistration away,
                                   Long stageId,
                                   Long ignoredId) {
        if (home.getId().equals(away.getId())) {
            throw new InvalidMatchException("Home and away teams must be different");
        }
        if (home.getStatus() != RegistrationStatus.APPROVED || away.getStatus() != RegistrationStatus.APPROVED) {
            throw new InvalidMatchException("Both teams must have an APPROVED registration");
        }
        if (!home.getCompetition().getId().equals(away.getCompetition().getId())) {
            throw new InvalidMatchException("The teams belong to different competitions");
        }
        if (!home.getCategory().getId().equals(away.getCategory().getId())) {
            throw new InvalidMatchException("The teams belong to different categories");
        }

        if (scheduledAt != null) {
            Competition competition = home.getCompetition();
            LocalDate matchDate = scheduledAt.toLocalDate();
            if (matchDate.isBefore(competition.getStartDate()) || matchDate.isAfter(competition.getEndDate())) {
                throw new InvalidMatchException("Match date must be within the competition period");
            }
        }

        boolean matchupExists = stageId == null
                ? repository.existsMatchupInRound(home.getId(), away.getId(), round, ignoredId, MatchStatus.CANCELED)
                : repository.existsMatchupInRoundForStage(
                        home.getId(), away.getId(), round, stageId, ignoredId, MatchStatus.CANCELED);
        if (matchupExists) {
            throw new InvalidMatchException("A match already exists between these teams in this round");
        }

        List<Long> regIds = List.of(home.getId(), away.getId());
        boolean teamInRound = stageId == null
                ? repository.existsTeamInRound(regIds, round, ignoredId, MatchStatus.CANCELED)
                : repository.existsTeamInRoundForStage(regIds, round, stageId, ignoredId, MatchStatus.CANCELED);
        if (teamInRound) {
            throw new InvalidMatchException("One of the teams already has a match in this round");
        }

        if (scheduledAt != null && repository.existsScheduleConflict(regIds, scheduledAt,
                ignoredId, MatchStatus.CANCELED)) {
            throw new InvalidMatchException("One of the teams already has a match at this time");
        }
    }

    private TeamRegistration findRegistration(Long id) {
        return teamRegistrationRepository.findById(id)
                .orElseThrow(() -> new TeamRegistrationNotFoundException("Team registration not found"));
    }
}
