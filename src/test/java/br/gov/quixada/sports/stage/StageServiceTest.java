package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryRepository;
import br.gov.quixada.sports.category.CategoryStatus;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.match.BracketSlot;
import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.MatchRepository;
import br.gov.quixada.sports.match.MatchStatus;
import br.gov.quixada.sports.match.RoundRobinScheduler;
import br.gov.quixada.sports.match.StandingsService;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.registration.TeamRegistrationRepository;
import br.gov.quixada.sports.stage.dto.BracketUpdateRequest;
import br.gov.quixada.sports.stage.dto.CategoryFormatConfigureRequest;
import br.gov.quixada.sports.stage.dto.StageGroupsUpdateRequest;
import br.gov.quixada.sports.stage.dto.StageMatchGenerateRequest;
import br.gov.quixada.sports.stage.exception.InvalidStageConfigurationException;
import br.gov.quixada.sports.stage.exception.StageAlreadyConfiguredException;
import br.gov.quixada.sports.stage.exception.StageNotEditableException;
import br.gov.quixada.sports.team.Team;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("StageService")
class StageServiceTest {

    @Mock
    private StageRepository stageRepository;

    @Mock
    private StageGroupRepository stageGroupRepository;

    @Mock
    private StageGroupTeamRepository stageGroupTeamRepository;

    @Mock
    private CompetitionRepository competitionRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private TeamRegistrationRepository teamRegistrationRepository;

    @Mock
    private MatchRepository matchRepository;

    private StageService service;
    private StageBlueprintCodec codec;

    @BeforeEach
    void setUp() {
        var clock = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneId.of("America/Fortaleza"));
        codec = new StageBlueprintCodec(new ObjectMapper());
        var bracketEngine = new KnockoutBracketEngine();
        var standingsService = new StandingsService(
                matchRepository, competitionRepository, categoryRepository, teamRegistrationRepository);
        var progressionService = new StageProgressionService(
                stageRepository, stageGroupRepository, stageGroupTeamRepository,
                matchRepository, standingsService, bracketEngine, codec, clock);

        service = new StageService(
                stageRepository,
                stageGroupRepository,
                stageGroupTeamRepository,
                competitionRepository,
                categoryRepository,
                teamRegistrationRepository,
                matchRepository,
                new RoundRobinScheduler(),
                standingsService,
                bracketEngine,
                progressionService,
                codec,
                clock
        );
    }

    private Competition activeCompetition() {
        return Competition.builder()
                .id(1L)
                .name("Quixadá Cup")
                .registrationStartDate(LocalDate.of(2026, 1, 1))
                .registrationEndDate(LocalDate.of(2026, 2, 1))
                .startDate(LocalDate.of(2026, 3, 1))
                .endDate(LocalDate.of(2026, 12, 31))
                .status(CompetitionStatus.IN_PROGRESS)
                .build();
    }

    private Category activeCategory(Competition comp) {
        return Category.builder()
                .id(10L)
                .name("Adulto")
                .competition(comp)
                .status(CategoryStatus.ACTIVE)
                .build();
    }

    private List<TeamRegistration> approvedTeams(Competition comp, Category cat, int count) {
        List<TeamRegistration> list = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            list.add(TeamRegistration.builder()
                    .id((long) i)
                    .competition(comp)
                    .category(cat)
                    .team(Team.builder().id((long) i).name("Team " + i).build())
                    .status(RegistrationStatus.APPROVED)
                    .build());
        }
        return list;
    }

    @Test
    @DisplayName("should configure GROUPS_AND_PLAYOFFS with balanced groups and empty playoff bracket")
    void shouldConfigureGroupsAndPlayoffs() {
        var comp = activeCompetition();
        var cat = activeCategory(comp);
        var teams = approvedTeams(comp, cat, 8);

        when(competitionRepository.findById(1L)).thenReturn(Optional.of(comp));
        when(categoryRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(cat));
        when(stageRepository.existsByCategoryIdAndStatusNot(10L, StageStatus.CANCELED)).thenReturn(false);
        when(matchRepository.existsActiveByCompetitionAndCategory(1L, 10L, MatchStatus.CANCELED)).thenReturn(false);
        when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(1L, 10L, RegistrationStatus.APPROVED))
                .thenReturn(teams);

        AtomicLong stageIds = new AtomicLong(100);
        when(stageRepository.save(any(Stage.class))).thenAnswer(inv -> {
            Stage s = inv.getArgument(0);
            return Stage.builder()
                    .id(stageIds.getAndIncrement())
                    .category(s.getCategory())
                    .stageOrder(s.getStageOrder())
                    .name(s.getName())
                    .type(s.getType())
                    .formatPreset(s.getFormatPreset())
                    .status(s.getStatus())
                    .configJson(s.getConfigJson())
                    .build();
        });
        AtomicLong groupIds = new AtomicLong(200);
        when(stageGroupRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<StageGroup> groups = inv.getArgument(0);
            return groups.stream().map(g -> StageGroup.builder()
                    .id(groupIds.getAndIncrement())
                    .stage(g.getStage())
                    .code(g.getCode())
                    .name(g.getName())
                    .groupOrder(g.getGroupOrder())
                    .build()).toList();
        });
        when(matchRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        var response = service.configureFormat(1L, 10L, new CategoryFormatConfigureRequest(
                FormatPreset.GROUPS_AND_PLAYOFFS, false, 2, 2, 4, true, true));

        assertThat(response.preset()).isEqualTo(FormatPreset.GROUPS_AND_PLAYOFFS);
        assertThat(response.stages()).hasSize(2);
        assertThat(response.stages().get(0).type()).isEqualTo(StageType.GROUP_STAGE);
        assertThat(response.stages().get(1).type()).isEqualTo(StageType.KNOCKOUT);
        assertThat(response.stages().get(1).config().thirdPlaceMatch()).isTrue();

        ArgumentCaptor<List<StageGroupTeam>> assignmentsCaptor = ArgumentCaptor.forClass(List.class);
        verify(stageGroupTeamRepository).saveAll(assignmentsCaptor.capture());
        assertThat(assignmentsCaptor.getValue()).hasSize(8);
    }

    @Test
    @DisplayName("should reject KNOCKOUT_CUP when approved team count is not an exact power of 2")
    void shouldRejectNonPowerOfTwoForKnockoutCup() {
        var comp = activeCompetition();
        var cat = activeCategory(comp);
        var teams = approvedTeams(comp, cat, 6);

        when(competitionRepository.findById(1L)).thenReturn(Optional.of(comp));
        when(categoryRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(cat));
        when(stageRepository.existsByCategoryIdAndStatusNot(10L, StageStatus.CANCELED)).thenReturn(false);
        when(matchRepository.existsActiveByCompetitionAndCategory(1L, 10L, MatchStatus.CANCELED)).thenReturn(false);
        when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(1L, 10L, RegistrationStatus.APPROVED))
                .thenReturn(teams);

        assertThatThrownBy(() -> service.configureFormat(1L, 10L, new CategoryFormatConfigureRequest(
                FormatPreset.KNOCKOUT_CUP, false, null, null, null, false, true)))
                .isInstanceOf(InvalidStageConfigurationException.class)
                .hasMessage("Knockout cup requires an exact power-of-2 number of approved teams (4, 8, 16, 32...)");
    }

    @Test
    @DisplayName("should throw 409 when configuring format for category that already has stages")
    void shouldRejectDuplicateConfiguration() {
        var comp = activeCompetition();
        var cat = activeCategory(comp);

        when(competitionRepository.findById(1L)).thenReturn(Optional.of(comp));
        when(categoryRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(cat));
        when(stageRepository.existsByCategoryIdAndStatusNot(10L, StageStatus.CANCELED)).thenReturn(true);

        assertThatThrownBy(() -> service.configureFormat(1L, 10L, new CategoryFormatConfigureRequest(
                FormatPreset.ROUND_ROBIN, false, null, null, null, false, true)))
                .isInstanceOf(StageAlreadyConfiguredException.class);
    }

    @Test
    @DisplayName("should reject manual group update if a team is assigned to two groups")
    void shouldRejectDuplicateTeamInManualGroupUpdate() {
        var comp = activeCompetition();
        var cat = activeCategory(comp);
        var stage = Stage.builder()
                .id(5L)
                .category(cat)
                .type(StageType.GROUP_STAGE)
                .status(StageStatus.DRAFT)
                .configJson(codec.serialize(StageConfig.groupStage(false, 2, 2, 0, 4, "CROSS_GROUP_CLASSIC")))
                .build();
        var g1 = StageGroup.builder().id(100L).stage(stage).code("A").name("Group A").groupOrder(1).build();
        var g2 = StageGroup.builder().id(101L).stage(stage).code("B").name("Group B").groupOrder(2).build();
        var teams = approvedTeams(comp, cat, 4);

        when(stageRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(stage));
        when(matchRepository.existsByStageIdAndStatusNot(5L, MatchStatus.CANCELED)).thenReturn(false);
        when(stageGroupRepository.findByStageIdOrderByGroupOrderAsc(5L)).thenReturn(List.of(g1, g2));
        when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(1L, 10L, RegistrationStatus.APPROVED))
                .thenReturn(teams);

        var request = new StageGroupsUpdateRequest(List.of(
                new StageGroupsUpdateRequest.GroupAssignment(100L, List.of(1L, 2L)),
                new StageGroupsUpdateRequest.GroupAssignment(101L, List.of(2L, 3L))
        ));

        assertThatThrownBy(() -> service.updateGroups(5L, request))
                .isInstanceOf(InvalidStageConfigurationException.class)
                .hasMessageContaining("multiple groups");
    }

    @Test
    @DisplayName("should allow manual Round 1 bracket adjustment when all matches are SCHEDULED and block once started")
    void shouldUpdateBracketWhenScheduledAndBlockWhenStarted() {
        var comp = activeCompetition();
        var cat = activeCategory(comp);
        var stage = Stage.builder()
                .id(6L)
                .category(cat)
                .type(StageType.KNOCKOUT)
                .formatPreset(FormatPreset.KNOCKOUT_CUP)
                .status(StageStatus.IN_PROGRESS)
                .configJson(codec.serialize(StageConfig.knockout(4, false)))
                .build();
        var teams = approvedTeams(comp, cat, 4);

        var finalMatch = Match.builder().id(3L).stage(stage).round(2).bracketPosition(1).status(MatchStatus.SCHEDULED).build();
        var semi1 = Match.builder().id(1L).stage(stage).round(1).bracketPosition(1)
                .homeRegistration(teams.get(0)).awayRegistration(teams.get(1))
                .nextMatch(finalMatch).nextMatchSlot(BracketSlot.HOME)
                .status(MatchStatus.SCHEDULED).build();
        var semi2 = Match.builder().id(2L).stage(stage).round(1).bracketPosition(2)
                .homeRegistration(teams.get(2)).awayRegistration(teams.get(3))
                .nextMatch(finalMatch).nextMatchSlot(BracketSlot.AWAY)
                .status(MatchStatus.SCHEDULED).build();

        when(stageRepository.findByIdForUpdate(6L)).thenReturn(Optional.of(stage));
        when(matchRepository.existsByStageIdAndStatusIn(6L, List.of(MatchStatus.IN_PROGRESS, MatchStatus.COMPLETED)))
                .thenReturn(false);
        when(matchRepository.findByStageIdAndRoundOrderByBracketPositionAscIdAsc(6L, 1))
                .thenReturn(List.of(semi1, semi2));
        when(matchRepository.findByStageIdOrderByRoundAscBracketPositionAscIdAsc(6L))
                .thenReturn(List.of(semi1, semi2, finalMatch));

        var updated = service.updateBracket(6L, new BracketUpdateRequest(List.of(
                new BracketUpdateRequest.BracketMatchPairing(1L, 1L, 4L),
                new BracketUpdateRequest.BracketMatchPairing(2L, 3L, 2L)
        )));

        assertThat(semi1.getAwayRegistration().getId()).isEqualTo(4L);
        assertThat(semi2.getAwayRegistration().getId()).isEqualTo(2L);
        assertThat(updated.rounds()).hasSize(2);

        // Now simulate a match has started -> 409
        when(matchRepository.existsByStageIdAndStatusIn(6L, List.of(MatchStatus.IN_PROGRESS, MatchStatus.COMPLETED)))
                .thenReturn(true);

        assertThatThrownBy(() -> service.updateBracket(6L, new BracketUpdateRequest(List.of(
                new BracketUpdateRequest.BracketMatchPairing(1L, 1L, 4L),
                new BracketUpdateRequest.BracketMatchPairing(2L, 3L, 2L)
        ))))
                .isInstanceOf(StageNotEditableException.class);
    }

    @Test
    @DisplayName("should generate group stage matches across all groups and start stage")
    void shouldGenerateGroupStageMatches() {
        var comp = activeCompetition();
        var cat = activeCategory(comp);
        var stage = Stage.builder()
                .id(5L)
                .category(cat)
                .type(StageType.GROUP_STAGE)
                .status(StageStatus.DRAFT)
                .configJson(codec.serialize(StageConfig.groupStage(false, 2, 1, 0, 2, "CROSS_GROUP_CLASSIC")))
                .build();
        var g1 = StageGroup.builder().id(100L).stage(stage).code("A").name("Group A").groupOrder(1).build();
        var g2 = StageGroup.builder().id(101L).stage(stage).code("B").name("Group B").groupOrder(2).build();
        var teams = approvedTeams(comp, cat, 4);

        when(stageRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(stage));
        when(matchRepository.existsByStageIdAndStatusNot(5L, MatchStatus.CANCELED)).thenReturn(false);
        when(stageGroupRepository.findByStageIdOrderByGroupOrderAsc(5L)).thenReturn(List.of(g1, g2));
        when(stageGroupTeamRepository.findByStageIdOrderByGroupGroupOrderAscIdAsc(5L)).thenReturn(List.of(
                StageGroupTeam.builder().stage(stage).group(g1).teamRegistration(teams.get(0)).build(),
                StageGroupTeam.builder().stage(stage).group(g1).teamRegistration(teams.get(1)).build(),
                StageGroupTeam.builder().stage(stage).group(g2).teamRegistration(teams.get(2)).build(),
                StageGroupTeam.builder().stage(stage).group(g2).teamRegistration(teams.get(3)).build()
        ));
        when(matchRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        var matches = service.generateStageMatches(5L,
                new StageMatchGenerateRequest(LocalDateTime.of(2026, 7, 1, 18, 0), 7, " Arena "));

        assertThat(matches).hasSize(2);
        assertThat(stage.getStatus()).isEqualTo(StageStatus.IN_PROGRESS);
        assertThat(matches).allSatisfy(m -> assertThat(m.getVenue()).isEqualTo("Arena"));
    }
}
