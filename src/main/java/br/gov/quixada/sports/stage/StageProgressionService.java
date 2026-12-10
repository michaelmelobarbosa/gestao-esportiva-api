package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.competition.exception.CompetitionNotEditableException;
import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.MatchRepository;
import br.gov.quixada.sports.match.MatchResolutionType;
import br.gov.quixada.sports.match.MatchStatus;
import br.gov.quixada.sports.match.StandingsService;
import br.gov.quixada.sports.match.dto.MatchAdministrativeDecisionRequest;
import br.gov.quixada.sports.match.dto.StandingsResponse;
import br.gov.quixada.sports.match.exception.InvalidMatchException;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.stage.exception.StageProgressionConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StageProgressionService {

    private static final List<MatchStatus> PENDING_MATCH_STATUSES =
            List.of(MatchStatus.SCHEDULED, MatchStatus.IN_PROGRESS);
    private static final List<MatchStatus> STARTED_OR_FINISHED_MATCH_STATUSES =
            List.of(MatchStatus.IN_PROGRESS, MatchStatus.COMPLETED);

    private final StageRepository stageRepository;
    private final StageGroupRepository stageGroupRepository;
    private final StageGroupTeamRepository stageGroupTeamRepository;
    private final MatchRepository matchRepository;
    private final StandingsService standingsService;
    private final KnockoutBracketEngine bracketEngine;
    private final StageBlueprintCodec blueprintCodec;
    private final Clock clock;

    @Transactional
    public void onMatchCompleted(Match match) {
        if (match == null || match.getStage() == null) {
            return;
        }
        Stage stage = match.getStage();
        if (stage.getStatus() == StageStatus.CANCELED) {
            return;
        }

        switch (stage.getType()) {
            case KNOCKOUT -> handleKnockoutMatchCompleted(match, stage);
            case GROUP_STAGE -> checkGroupStageCompletion(stage);
            case ROUND_ROBIN -> {
                if (matchRepository.countByStageIdAndStatusIn(stage.getId(), PENDING_MATCH_STATUSES) == 0) {
                    stage.complete();
                }
            }
        }
    }

    @Transactional
    public Match applyAdministrativeDecision(Match match, MatchAdministrativeDecisionRequest request) {
        if (match.getStatus() != MatchStatus.COMPLETED) {
            throw new InvalidMatchException("Administrative decision can only override a COMPLETED match");
        }
        if (match.getHomeRegistration() == null || match.getAwayRegistration() == null) {
            throw new InvalidMatchException("Both teams must be defined to apply an administrative decision");
        }
        Competition competition = match.resolveCompetition();
        if (competition != null) {
            CompetitionStatus competitionStatus = competition.calculateStatus(LocalDate.now(clock));
            if (competitionStatus == CompetitionStatus.CANCELED || competitionStatus == CompetitionStatus.COMPLETED) {
                throw new CompetitionNotEditableException(
                        "Cannot apply administrative decision in a canceled or completed competition");
            }
        }

        if ((request.homePenaltyGoals() == null) != (request.awayPenaltyGoals() == null)) {
            throw new InvalidMatchException("Both home and away penalty goals must be provided together");
        }

        if (match.isKnockout()) {
            applyKnockoutAdministrativeDecision(match, request);
        } else if (match.getStage() != null && match.getStage().getType() == StageType.GROUP_STAGE) {
            applyGroupStageAdministrativeDecision(match, request);
        } else {
            applyNonKnockoutScoreOverride(match, request);
        }
        return match;
    }

    @Transactional
    public List<Stage> handleKnockoutWithdrawalsAndFindAffectedGroupStages(Long registrationId, LocalDateTime now) {
        List<Match> knockoutMatches = matchRepository.findCancelableKnockoutByRegistration(
                registrationId, PENDING_MATCH_STATUSES, StageType.KNOCKOUT);

        for (Match match : knockoutMatches) {
            TeamRegistration opponent = resolveOpponent(match, registrationId);
            if (opponent != null && opponent.getStatus() == RegistrationStatus.APPROVED) {
                boolean opponentIsHome = match.getHomeRegistration() != null
                        && Objects.equals(match.getHomeRegistration().getId(), opponent.getId());
                int homeGoals = opponentIsHome ? 3 : 0;
                int awayGoals = opponentIsHome ? 0 : 3;
                match.recordResult(homeGoals, awayGoals, null, null, opponent, MatchResolutionType.WALKOVER);
                match.updateNotes("Automatic walkover due to opponent withdrawal");
                onMatchCompleted(match);
            } else {
                match.changeStatus(MatchStatus.CANCELED, now);
            }
        }

        List<Match> activeGroupMatches = matchRepository.findActiveGroupMatchesByRegistration(
                registrationId, PENDING_MATCH_STATUSES, StageType.GROUP_STAGE);
        Map<Long, Stage> uniqueStages = new LinkedHashMap<>();
        for (Match m : activeGroupMatches) {
            if (m.getStage() != null) {
                uniqueStages.put(m.getStage().getId(), m.getStage());
            }
        }
        return List.copyOf(uniqueStages.values());
    }

    @Transactional
    public void checkCompletionForStages(List<Stage> stages) {
        for (Stage stage : stages) {
            if (stage.getType() == StageType.GROUP_STAGE) {
                checkGroupStageCompletion(stage);
            }
        }
    }

    public List<KnockoutBracketEngine.GroupStandingEntry> computeGroupStandingEntries(Stage groupStage) {
        List<StageGroup> groups = stageGroupRepository.findByStageIdOrderByGroupOrderAsc(groupStage.getId());
        List<StageGroupTeam> groupTeams = stageGroupTeamRepository
                .findByStageIdOrderByGroupGroupOrderAscIdAsc(groupStage.getId());

        Map<Long, List<TeamRegistration>> participantsByGroup = new LinkedHashMap<>();
        for (StageGroup group : groups) {
            participantsByGroup.put(group.getId(), new ArrayList<>());
        }
        for (StageGroupTeam sgt : groupTeams) {
            participantsByGroup
                    .computeIfAbsent(sgt.getGroup().getId(), k -> new ArrayList<>())
                    .add(sgt.getTeamRegistration());
        }

        List<Match> completedMatches = matchRepository.findByStageIdAndStatus(groupStage.getId(), MatchStatus.COMPLETED);
        Map<Long, List<Match>> matchesByGroup = new LinkedHashMap<>();
        for (Match m : completedMatches) {
            if (m.getGroup() != null) {
                matchesByGroup.computeIfAbsent(m.getGroup().getId(), k -> new ArrayList<>()).add(m);
            }
        }

        List<KnockoutBracketEngine.GroupStandingEntry> entries = new ArrayList<>(groups.size());
        for (StageGroup group : groups) {
            List<TeamRegistration> participants = participantsByGroup.getOrDefault(group.getId(), List.of());
            List<Match> groupCompleted = matchesByGroup.getOrDefault(group.getId(), List.of());
            List<StandingsResponse> standings = standingsService
                    .calculateFromParticipantsAndMatches(participants, groupCompleted);

            Map<Long, TeamRegistration> byId = participants.stream()
                    .collect(Collectors.toMap(TeamRegistration::getId, Function.identity(), (a, b) -> a));

            List<TeamRegistration> orderedRegs = new ArrayList<>(standings.size());
            for (StandingsResponse row : standings) {
                TeamRegistration reg = byId.get(row.teamRegistrationId());
                if (reg != null) {
                    orderedRegs.add(reg);
                }
            }
            entries.add(new KnockoutBracketEngine.GroupStandingEntry(group, List.copyOf(orderedRegs), standings));
        }
        return List.copyOf(entries);
    }

    private void handleKnockoutMatchCompleted(Match match, Stage stage) {
        if (match.getNextMatch() != null && match.getWinnerRegistration() != null) {
            match.getNextMatch().assignSlot(match.getNextMatchSlot(), match.getWinnerRegistration());
        }
        if (match.getLoserNextMatch() != null && match.getWinnerRegistration() != null) {
            TeamRegistration loser = resolveLoser(match, match.getWinnerRegistration());
            if (loser != null && loser.getStatus() == RegistrationStatus.APPROVED) {
                match.getLoserNextMatch().assignSlot(match.getLoserNextMatchSlot(), loser);
            }
        }
        if (matchRepository.countByStageIdAndStatusIn(stage.getId(), PENDING_MATCH_STATUSES) == 0) {
            stage.complete();
        }
    }

    private void checkGroupStageCompletion(Stage groupStage) {
        if (matchRepository.countByStageIdAndStatusIn(groupStage.getId(), PENDING_MATCH_STATUSES) > 0) {
            return;
        }
        groupStage.complete();

        Optional<Stage> nextStageOpt = stageRepository.findByCategoryIdAndStageOrderAndStatusNot(
                groupStage.getCategory().getId(),
                groupStage.getStageOrder() + 1,
                StageStatus.CANCELED);
        if (nextStageOpt.isPresent()) {
            Stage nextStage = nextStageOpt.get();
            if (nextStage.getType() == StageType.KNOCKOUT
                    && !matchRepository.existsByStageIdAndStatusIn(nextStage.getId(), STARTED_OR_FINISHED_MATCH_STATUSES)) {
                populatePlayoffsFromGroupStage(groupStage, nextStage);
                nextStage.start();
            }
        }
    }

    private void populatePlayoffsFromGroupStage(Stage groupStage, Stage knockoutStage) {
        List<KnockoutBracketEngine.GroupStandingEntry> entries = computeGroupStandingEntries(groupStage);
        StageConfig config = blueprintCodec.deserialize(groupStage.getConfigJson());
        List<KnockoutBracketEngine.BracketPairing> pairings = bracketEngine.seedPlayoffsFromGroups(entries, config);

        List<Match> round1Matches = matchRepository.findByStageIdAndRoundOrderByBracketPositionAscIdAsc(
                knockoutStage.getId(), 1);
        if (round1Matches.size() != pairings.size()) {
            throw new StageProgressionConflictException(
                    "Playoff Round 1 match count does not match qualified pairings count");
        }
        for (int i = 0; i < pairings.size(); i++) {
            KnockoutBracketEngine.BracketPairing pairing = pairings.get(i);
            round1Matches.get(i).setRegistrations(pairing.home(), pairing.away());
        }
    }

    private void applyKnockoutAdministrativeDecision(Match match, MatchAdministrativeDecisionRequest request) {
        if (match.getNextMatch() != null && match.getNextMatch().getStatus() != MatchStatus.SCHEDULED) {
            throw new StageProgressionConflictException(
                    "Cannot override match result because the next match has already started or completed");
        }
        if (match.getLoserNextMatch() != null && match.getLoserNextMatch().getStatus() != MatchStatus.SCHEDULED) {
            throw new StageProgressionConflictException(
                    "Cannot override match result because the third-place match has already started or completed");
        }

        if ((request.homeGoals() == null) != (request.awayGoals() == null)) {
            throw new InvalidMatchException("Both home and away goals must be provided together");
        }

        Integer effectiveHomeGoals = request.homeGoals() != null ? request.homeGoals() : match.getHomeGoals();
        Integer effectiveAwayGoals = request.awayGoals() != null ? request.awayGoals() : match.getAwayGoals();
        Integer effectiveHomePen = request.homeGoals() != null
                ? request.homePenaltyGoals()
                : (request.homePenaltyGoals() != null ? request.homePenaltyGoals() : match.getHomePenaltyGoals());
        Integer effectiveAwayPen = request.awayGoals() != null
                ? request.awayPenaltyGoals()
                : (request.awayPenaltyGoals() != null ? request.awayPenaltyGoals() : match.getAwayPenaltyGoals());

        TeamRegistration newWinner;
        if (request.winnerRegistrationId() != null) {
            newWinner = resolveParticipant(match, request.winnerRegistrationId());
        } else {
            if (effectiveHomeGoals == null || effectiveAwayGoals == null) {
                throw new InvalidMatchException("Provide either winnerRegistrationId or match goals");
            }
            newWinner = deriveKnockoutWinner(
                    match, effectiveHomeGoals, effectiveAwayGoals, effectiveHomePen, effectiveAwayPen);
        }

        match.applyAdministrativeDecision(
                effectiveHomeGoals, effectiveAwayGoals, effectiveHomePen, effectiveAwayPen, newWinner, request.notes());

        if (match.getNextMatch() != null) {
            match.getNextMatch().assignSlot(match.getNextMatchSlot(), newWinner);
        }
        if (match.getLoserNextMatch() != null) {
            TeamRegistration newLoser = resolveLoser(match, newWinner);
            if (newLoser != null && newLoser.getStatus() == RegistrationStatus.APPROVED) {
                match.getLoserNextMatch().assignSlot(match.getLoserNextMatchSlot(), newLoser);
            }
        }
    }

    private void applyGroupStageAdministrativeDecision(Match match, MatchAdministrativeDecisionRequest request) {
        Stage groupStage = match.getStage();
        Optional<Stage> nextStageOpt = stageRepository.findByCategoryIdAndStageOrderAndStatusNot(
                groupStage.getCategory().getId(),
                groupStage.getStageOrder() + 1,
                StageStatus.CANCELED);

        if (nextStageOpt.isPresent()
                && matchRepository.existsByStageIdAndStatusIn(
                        nextStageOpt.get().getId(), STARTED_OR_FINISHED_MATCH_STATUSES)) {
            throw new StageProgressionConflictException(
                    "Cannot override group match result because the playoffs have already started or completed");
        }

        applyNonKnockoutScoreOverride(match, request);

        if (groupStage.getStatus() == StageStatus.COMPLETED && nextStageOpt.isPresent()) {
            Stage nextStage = nextStageOpt.get();
            if (nextStage.getType() == StageType.KNOCKOUT) {
                populatePlayoffsFromGroupStage(groupStage, nextStage);
            }
        }
    }

    private void applyNonKnockoutScoreOverride(Match match, MatchAdministrativeDecisionRequest request) {
        if (request.homePenaltyGoals() != null || request.awayPenaltyGoals() != null) {
            throw new InvalidMatchException("Penalty shootout goals are only allowed in knockout matches");
        }
        if ((request.homeGoals() == null) != (request.awayGoals() == null)) {
            throw new InvalidMatchException("Both home and away goals must be provided together");
        }

        Integer homeGoals;
        Integer awayGoals;
        TeamRegistration winner;

        if (request.homeGoals() != null) {
            homeGoals = request.homeGoals();
            awayGoals = request.awayGoals();
            if (request.winnerRegistrationId() != null) {
                winner = resolveParticipant(match, request.winnerRegistrationId());
            } else if (homeGoals > awayGoals) {
                winner = match.getHomeRegistration();
            } else if (awayGoals > homeGoals) {
                winner = match.getAwayRegistration();
            } else {
                winner = null;
            }
        } else if (request.winnerRegistrationId() != null) {
            winner = resolveParticipant(match, request.winnerRegistrationId());
            boolean homeWins = Objects.equals(winner.getId(), match.getHomeRegistration().getId());
            homeGoals = homeWins ? 3 : 0;
            awayGoals = homeWins ? 0 : 3;
        } else {
            throw new InvalidMatchException("Provide either goals or a winner registration id");
        }

        match.applyAdministrativeDecision(homeGoals, awayGoals, null, null, winner, request.notes());
    }

    private TeamRegistration deriveKnockoutWinner(Match match,
                                                  int homeGoals,
                                                  int awayGoals,
                                                  Integer homePen,
                                                  Integer awayPen) {
        if (homeGoals > awayGoals) {
            return match.getHomeRegistration();
        }
        if (awayGoals > homeGoals) {
            return match.getAwayRegistration();
        }
        if (homePen == null || awayPen == null || homePen.equals(awayPen)) {
            throw new InvalidMatchException(
                    "Knockout match tied in regular time requires a non-tied penalty shootout or winnerRegistrationId");
        }
        return homePen > awayPen ? match.getHomeRegistration() : match.getAwayRegistration();
    }

    private TeamRegistration resolveParticipant(Match match, Long registrationId) {
        if (match.getHomeRegistration() != null
                && Objects.equals(match.getHomeRegistration().getId(), registrationId)) {
            return match.getHomeRegistration();
        }
        if (match.getAwayRegistration() != null
                && Objects.equals(match.getAwayRegistration().getId(), registrationId)) {
            return match.getAwayRegistration();
        }
        throw new InvalidMatchException("Winner registration does not belong to this match");
    }

    private TeamRegistration resolveLoser(Match match, TeamRegistration winner) {
        if (winner == null || match.getHomeRegistration() == null || match.getAwayRegistration() == null) {
            return null;
        }
        if (Objects.equals(match.getHomeRegistration().getId(), winner.getId())) {
            return match.getAwayRegistration();
        }
        if (Objects.equals(match.getAwayRegistration().getId(), winner.getId())) {
            return match.getHomeRegistration();
        }
        return null;
    }

    private TeamRegistration resolveOpponent(Match match, Long registrationId) {
        if (match.getHomeRegistration() != null
                && Objects.equals(match.getHomeRegistration().getId(), registrationId)) {
            return match.getAwayRegistration();
        }
        if (match.getAwayRegistration() != null
                && Objects.equals(match.getAwayRegistration().getId(), registrationId)) {
            return match.getHomeRegistration();
        }
        return null;
    }
}
