package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryRepository;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.match.BracketSlot;
import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.MatchRepository;
import br.gov.quixada.sports.match.MatchResolutionType;
import br.gov.quixada.sports.match.MatchStatus;
import br.gov.quixada.sports.match.StandingsService;
import br.gov.quixada.sports.match.dto.MatchAdministrativeDecisionRequest;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.registration.TeamRegistrationRepository;
import br.gov.quixada.sports.stage.exception.StageProgressionConflictException;
import br.gov.quixada.sports.team.Team;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("StageProgressionService")
class StageProgressionServiceTest {

    @Mock
    private StageRepository stageRepository;

    @Mock
    private StageGroupRepository stageGroupRepository;

    @Mock
    private StageGroupTeamRepository stageGroupTeamRepository;

    @Mock
    private MatchRepository matchRepository;

    @Mock
    private CompetitionRepository competitionRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private TeamRegistrationRepository teamRegistrationRepository;

    private StageProgressionService service;
    private StageBlueprintCodec codec;

    @BeforeEach
    void setUp() {
        var clock = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneId.of("America/Fortaleza"));
        codec = new StageBlueprintCodec(new ObjectMapper());
        var standingsService = new StandingsService(
                matchRepository, competitionRepository, categoryRepository, teamRegistrationRepository);
        service = new StageProgressionService(
                stageRepository,
                stageGroupRepository,
                stageGroupTeamRepository,
                matchRepository,
                standingsService,
                new KnockoutBracketEngine(),
                codec,
                clock
        );
    }

    private TeamRegistration teamReg(long id, String name, Category cat, Competition comp) {
        return TeamRegistration.builder()
                .id(id)
                .competition(comp)
                .category(cat)
                .team(Team.builder().id(id).name(name).build())
                .status(RegistrationStatus.APPROVED)
                .build();
    }

    private Competition competition() {
        return Competition.builder()
                .id(1L)
                .name("Cup")
                .registrationStartDate(LocalDate.of(2026, 1, 1))
                .registrationEndDate(LocalDate.of(2026, 2, 1))
                .startDate(LocalDate.of(2026, 3, 1))
                .endDate(LocalDate.of(2026, 12, 31))
                .status(CompetitionStatus.IN_PROGRESS)
                .build();
    }

    @Test
    @DisplayName("should propagate semi winner to final and loser to 3rd place match, and complete stage after final")
    void shouldPropagateWinnerAndLoserInKnockout() {
        var comp = competition();
        var cat = Category.builder().id(10L).name("Adulto").competition(comp).build();
        var stage = Stage.builder().id(5L).category(cat).type(StageType.KNOCKOUT).status(StageStatus.IN_PROGRESS).build();

        var t1 = teamReg(1L, "Alpha", cat, comp);
        var t2 = teamReg(2L, "Beta", cat, comp);

        var finalMatch = Match.builder().id(30L).stage(stage).round(2).bracketPosition(1).status(MatchStatus.SCHEDULED).build();
        var thirdPlace = Match.builder().id(31L).stage(stage).round(2).bracketPosition(2).thirdPlace(true).status(MatchStatus.SCHEDULED).build();
        var semi1 = Match.builder()
                .id(10L)
                .stage(stage)
                .round(1)
                .bracketPosition(1)
                .homeRegistration(t1)
                .awayRegistration(t2)
                .nextMatch(finalMatch)
                .nextMatchSlot(BracketSlot.HOME)
                .loserNextMatch(thirdPlace)
                .loserNextMatchSlot(BracketSlot.HOME)
                .status(MatchStatus.IN_PROGRESS)
                .build();

        semi1.recordResult(2, 0);
        when(matchRepository.countByStageIdAndStatusIn(5L, List.of(MatchStatus.SCHEDULED, MatchStatus.IN_PROGRESS)))
                .thenReturn(2L);

        service.onMatchCompleted(semi1);

        assertThat(finalMatch.getHomeRegistration()).isSameAs(t1);
        assertThat(thirdPlace.getHomeRegistration()).isSameAs(t2);
        assertThat(stage.getStatus()).isEqualTo(StageStatus.IN_PROGRESS);

        // Now simulate last match completion -> stage completes
        when(matchRepository.countByStageIdAndStatusIn(5L, List.of(MatchStatus.SCHEDULED, MatchStatus.IN_PROGRESS)))
                .thenReturn(0L);
        service.onMatchCompleted(finalMatch);
        assertThat(stage.getStatus()).isEqualTo(StageStatus.COMPLETED);
    }

    @Test
    @DisplayName("should re-propagate new winner and loser on administrative override while next matches are SCHEDULED, and block when started")
    void shouldApplyAdministrativeOverrideAndEnforceSafetyLock() {
        var comp = competition();
        var cat = Category.builder().id(10L).name("Adulto").competition(comp).build();
        var stage = Stage.builder().id(5L).category(cat).type(StageType.KNOCKOUT).status(StageStatus.IN_PROGRESS).build();

        var t1 = teamReg(1L, "Alpha", cat, comp);
        var t2 = teamReg(2L, "Beta", cat, comp);

        var finalMatch = Match.builder().id(30L).stage(stage).round(2).bracketPosition(1).status(MatchStatus.SCHEDULED).build();
        var thirdPlace = Match.builder().id(31L).stage(stage).round(2).bracketPosition(2).thirdPlace(true).status(MatchStatus.SCHEDULED).build();
        var semi1 = Match.builder()
                .id(10L)
                .stage(stage)
                .round(1)
                .bracketPosition(1)
                .homeRegistration(t1)
                .awayRegistration(t2)
                .nextMatch(finalMatch)
                .nextMatchSlot(BracketSlot.HOME)
                .loserNextMatch(thirdPlace)
                .loserNextMatchSlot(BracketSlot.HOME)
                .status(MatchStatus.IN_PROGRESS)
                .build();

        semi1.recordResult(2, 0);
        finalMatch.assignSlot(BracketSlot.HOME, t1);
        thirdPlace.assignSlot(BracketSlot.HOME, t2);

        // Admin overrides because Alpha fielded an irregular player -> Beta advances instead!
        service.applyAdministrativeDecision(semi1,
                new MatchAdministrativeDecisionRequest(null, null, null, null, 2L, "Irregular athlete"));

        assertThat(semi1.getResolutionType()).isEqualTo(MatchResolutionType.ADMINISTRATIVE_DECISION);
        assertThat(semi1.getWinnerRegistration()).isSameAs(t2);
        assertThat(semi1.getNotes()).isEqualTo("Irregular athlete");
        assertThat(finalMatch.getHomeRegistration()).isSameAs(t2);
        assertThat(thirdPlace.getHomeRegistration()).isSameAs(t1);

        // Once final starts, override is blocked with 409
        finalMatch.changeStatus(MatchStatus.IN_PROGRESS, LocalDateTime.of(2026, 6, 15, 10, 0));

        assertThatThrownBy(() -> service.applyAdministrativeDecision(semi1,
                new MatchAdministrativeDecisionRequest(null, null, null, null, 1L, "Revert")))
                .isInstanceOf(StageProgressionConflictException.class);
    }

    @Test
    @DisplayName("should populate playoff stage automatically when last group stage match completes")
    void shouldAutoPopulatePlayoffsWhenGroupStageCompletes() {
        var comp = competition();
        var cat = Category.builder().id(10L).name("Adulto").competition(comp).build();
        var groupStage = Stage.builder()
                .id(5L)
                .category(cat)
                .stageOrder(1)
                .type(StageType.GROUP_STAGE)
                .status(StageStatus.IN_PROGRESS)
                .configJson(codec.serialize(StageConfig.groupStage(false, 2, 2, 0, 4, "CROSS_GROUP_CLASSIC")))
                .build();
        var playoffStage = Stage.builder()
                .id(6L)
                .category(cat)
                .stageOrder(2)
                .type(StageType.KNOCKOUT)
                .status(StageStatus.DRAFT)
                .configJson(codec.serialize(StageConfig.knockout(4, false)))
                .build();

        var gA = StageGroup.builder().id(100L).stage(groupStage).code("A").name("Group A").groupOrder(1).build();
        var gB = StageGroup.builder().id(101L).stage(groupStage).code("B").name("Group B").groupOrder(2).build();

        var a1 = teamReg(1L, "A1", cat, comp);
        var a2 = teamReg(2L, "A2", cat, comp);
        var b1 = teamReg(3L, "B1", cat, comp);
        var b2 = teamReg(4L, "B2", cat, comp);

        var mA = Match.builder().id(10L).stage(groupStage).group(gA).round(1)
                .homeRegistration(a1).awayRegistration(a2).homeGoals(2).awayGoals(0).status(MatchStatus.COMPLETED).build();
        var mB = Match.builder().id(11L).stage(groupStage).group(gB).round(1)
                .homeRegistration(b1).awayRegistration(b2).homeGoals(3).awayGoals(1).status(MatchStatus.COMPLETED).build();

        var semi1 = Match.builder().id(20L).stage(playoffStage).round(1).bracketPosition(1).status(MatchStatus.SCHEDULED).build();
        var semi2 = Match.builder().id(21L).stage(playoffStage).round(1).bracketPosition(2).status(MatchStatus.SCHEDULED).build();

        when(matchRepository.countByStageIdAndStatusIn(5L, List.of(MatchStatus.SCHEDULED, MatchStatus.IN_PROGRESS)))
                .thenReturn(0L);
        when(stageRepository.findByCategoryIdAndStageOrderAndStatusNot(10L, 2, StageStatus.CANCELED))
                .thenReturn(Optional.of(playoffStage));
        when(matchRepository.existsByStageIdAndStatusIn(6L, List.of(MatchStatus.IN_PROGRESS, MatchStatus.COMPLETED)))
                .thenReturn(false);
        when(stageGroupRepository.findByStageIdOrderByGroupOrderAsc(5L)).thenReturn(List.of(gA, gB));
        when(stageGroupTeamRepository.findByStageIdOrderByGroupGroupOrderAscIdAsc(5L)).thenReturn(List.of(
                StageGroupTeam.builder().stage(groupStage).group(gA).teamRegistration(a1).build(),
                StageGroupTeam.builder().stage(groupStage).group(gA).teamRegistration(a2).build(),
                StageGroupTeam.builder().stage(groupStage).group(gB).teamRegistration(b1).build(),
                StageGroupTeam.builder().stage(groupStage).group(gB).teamRegistration(b2).build()
        ));
        when(matchRepository.findByStageIdAndStatus(5L, MatchStatus.COMPLETED)).thenReturn(List.of(mA, mB));
        when(matchRepository.findByStageIdAndRoundOrderByBracketPositionAscIdAsc(6L, 1))
                .thenReturn(List.of(semi1, semi2));

        service.onMatchCompleted(mB);

        assertThat(groupStage.getStatus()).isEqualTo(StageStatus.COMPLETED);
        assertThat(playoffStage.getStatus()).isEqualTo(StageStatus.IN_PROGRESS);
        // Classic cross: 1A vs 2B, 1B vs 2A
        assertThat(semi1.getHomeRegistration()).isSameAs(a1);
        assertThat(semi1.getAwayRegistration()).isSameAs(b2);
        assertThat(semi2.getHomeRegistration()).isSameAs(b1);
        assertThat(semi2.getAwayRegistration()).isSameAs(a2);
    }

    @Test
    @DisplayName("should award automatic walkover and advance opponent when a team withdraws mid-knockout")
    void shouldAwardWalkoverOnKnockoutWithdrawal() {
        var comp = competition();
        var cat = Category.builder().id(10L).name("Adulto").competition(comp).build();
        var stage = Stage.builder().id(5L).category(cat).type(StageType.KNOCKOUT).status(StageStatus.IN_PROGRESS).build();

        var withdrawn = teamReg(1L, "Quitter", cat, comp);
        withdrawn.changeStatus(RegistrationStatus.CANCELED, LocalDateTime.of(2026, 6, 15, 9, 0));
        var survivor = teamReg(2L, "Survivor", cat, comp);

        var finalMatch = Match.builder().id(30L).stage(stage).round(2).bracketPosition(1).status(MatchStatus.SCHEDULED).build();
        var semi1 = Match.builder()
                .id(10L)
                .stage(stage)
                .round(1)
                .bracketPosition(1)
                .homeRegistration(withdrawn)
                .awayRegistration(survivor)
                .nextMatch(finalMatch)
                .nextMatchSlot(BracketSlot.HOME)
                .status(MatchStatus.SCHEDULED)
                .build();

        when(matchRepository.findCancelableKnockoutByRegistration(
                1L, List.of(MatchStatus.SCHEDULED, MatchStatus.IN_PROGRESS), StageType.KNOCKOUT))
                .thenReturn(List.of(semi1));
        when(matchRepository.countByStageIdAndStatusIn(5L, List.of(MatchStatus.SCHEDULED, MatchStatus.IN_PROGRESS)))
                .thenReturn(1L);
        when(matchRepository.findActiveGroupMatchesByRegistration(
                1L, List.of(MatchStatus.SCHEDULED, MatchStatus.IN_PROGRESS), StageType.GROUP_STAGE))
                .thenReturn(List.of());

        service.handleKnockoutWithdrawalsAndFindAffectedGroupStages(1L, LocalDateTime.of(2026, 6, 15, 9, 0));

        assertThat(semi1.getStatus()).isEqualTo(MatchStatus.COMPLETED);
        assertThat(semi1.getResolutionType()).isEqualTo(MatchResolutionType.WALKOVER);
        assertThat(semi1.getHomeGoals()).isEqualTo(0);
        assertThat(semi1.getAwayGoals()).isEqualTo(3);
        assertThat(semi1.getWinnerRegistration()).isSameAs(survivor);
        assertThat(finalMatch.getHomeRegistration()).isSameAs(survivor);
    }
}
