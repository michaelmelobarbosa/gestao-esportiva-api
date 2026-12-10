package br.gov.quixada.sports.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import br.gov.quixada.sports.match.dto.StandingsResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryRepository;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.team.Team;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.registration.TeamRegistrationRepository;
import br.gov.quixada.sports.registration.RegistrationStatus;

@ExtendWith(MockitoExtension.class)
@DisplayName("StandingsService")
class StandingsServiceTest {

    @Mock
    private MatchRepository repository;

    @Mock
    private CompetitionRepository competitionRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private TeamRegistrationRepository teamRegistrationRepository;

    private StandingsService service;

    @BeforeEach
    void setUp() {
        service = new StandingsService(repository, competitionRepository, categoryRepository,
                teamRegistrationRepository);
        var competition = Competition.builder().id(1L).name("Copa").build();
        var category = Category.builder().id(10L).name("Sub-20").competition(competition).build();
        lenient().when(competitionRepository.findById(1L)).thenReturn(Optional.of(competition));
        lenient().when(categoryRepository.findById(10L)).thenReturn(Optional.of(category));
        lenient().when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                1L, 10L, RegistrationStatus.APPROVED)).thenReturn(List.of());
    }

    private TeamRegistration registration(Long id, String teamName) {
        var competition = Competition.builder().id(1L).name("Copa").build();
        var category = Category.builder().id(10L).name("Sub-20").competition(competition).build();
        var team = Team.builder().id(id).name(teamName).build();
        return TeamRegistration.builder()
                .id(id)
                .competition(competition)
                .category(category)
                .team(team)
                .build();
    }

    private Match match(Long id, TeamRegistration home, TeamRegistration away,
                            int homeGoals, int awayGoals, MatchStatus status) {
        return Match.builder()
                .id(id)
                .homeRegistration(home)
                .awayRegistration(away)
                .homeGoals(homeGoals)
                .awayGoals(awayGoals)
                .status(status)
                .build();
    }

    @Test
    @DisplayName("should calculate points, goal difference and sort by points/goal difference")
    void shouldCalculateStandings() {
        var a = registration(1L, "Team A");
        var b = registration(2L, "Team B");
        var c = registration(3L, "Team C");

        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(List.of(
                match(1L, a, b, 2, 1, MatchStatus.COMPLETED),
                match(2L, c, a, 1, 0, MatchStatus.COMPLETED),
                match(3L, b, c, 0, 0, MatchStatus.CANCELED)
        ));

        var standings = service.calculate(1L, 10L);

        assertThat(standings).hasSize(3);
        assertThat(standings.get(0).teamName()).isEqualTo("Team C");
        assertThat(standings.get(0).points()).isEqualTo(3);
        assertThat(standings.get(0).goalDifference()).isEqualTo(1);
        assertThat(standings.get(1).teamName()).isEqualTo("Team A");
        assertThat(standings.get(1).points()).isEqualTo(3);
        assertThat(standings.get(1).goalDifference()).isZero();
        assertThat(standings.get(2).teamName()).isEqualTo("Team B");
        assertThat(standings.get(2).points()).isZero();
    }

    @Test
    @DisplayName("should count draws and points percentage")
    void shouldCountDrawsAndPointsPercentage() {
        var a = registration(1L, "Team A");
        var b = registration(2L, "Team B");

        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(List.of(
                match(1L, a, b, 1, 1, MatchStatus.COMPLETED)
        ));

        var standings = service.calculate(1L, 10L);

        assertThat(standings).allSatisfy(row -> {
            assertThat(row.points()).isEqualTo(1);
            assertThat(row.draws()).isEqualTo(1);
            assertThat(row.played()).isEqualTo(1);
            assertThat(row.pointsPercentage()).isEqualTo(33.33);
        });
    }

    @Test
    @DisplayName("should ignore matches that are not completed")
    void shouldIgnoreNonCompletedMatches() {
        var a = registration(1L, "Team A");
        var b = registration(2L, "Team B");

        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(List.of(
                match(1L, a, b, 2, 1, MatchStatus.IN_PROGRESS),
                match(2L, a, b, 2, 1, MatchStatus.SCHEDULED)
        ));

        assertThat(service.calculate(1L, 10L)).isEmpty();
    }

    @Test
    @DisplayName("should include approved team even without matches")
    void shouldIncludeTeamWithoutMatches() {
        var approved = registration(1L, "Team A");
        when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                1L, 10L, RegistrationStatus.APPROVED)).thenReturn(List.of(approved));
        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(List.of());

        var standings = service.calculate(1L, 10L);

        assertThat(standings).hasSize(1);
        assertThat(standings.get(0).teamName()).isEqualTo("Team A");
        assertThat(standings.get(0).points()).isZero();
        assertThat(standings.get(0).played()).isZero();
    }

    @Test
    @DisplayName("should throw 404 when competition does not exist")
    void shouldThrowNotFoundWhenCompetitionDoesNotExist() {
        when(competitionRepository.findById(99L)).thenReturn(Optional.empty());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.calculate(99L, 10L))
                .isInstanceOf(br.gov.quixada.sports.competition.exception.CompetitionNotFoundException.class);
    }

    @Test
    @DisplayName("should throw 404 when category does not exist")
    void shouldThrowNotFoundWhenCategoryDoesNotExist() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.calculate(1L, 99L))
                .isInstanceOf(br.gov.quixada.sports.category.exception.CategoryNotFoundException.class);
    }

    @Test
    @DisplayName("should reject category from another competition")
    void shouldRejectCategoryFromOtherCompetition() {
        var otherCompetition = Competition.builder().id(2L).name("Outra").build();
        var otherCategory = Category.builder().id(10L).name("Sub-20").competition(otherCompetition).build();
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(otherCategory));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.calculate(1L, 10L))
                .isInstanceOf(br.gov.quixada.sports.registration.exception.InvalidRegistrationException.class);
    }

    @Test
    @DisplayName("should break 2-way tie using head-to-head result")
    void shouldBreakTwoWayTieUsingHeadToHead() {
        var alpha = registration(1L, "Alpha");
        var beta = registration(2L, "Beta");
        var gamma = registration(3L, "Gamma");
        var delta = registration(4L, "Delta");

        // Alpha and Beta both finish with 3 pts, 1W, 0 GD, 2 GF; Beta beat Alpha 1-0
        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(List.of(
                match(1L, beta, alpha, 1, 0, MatchStatus.COMPLETED),
                match(2L, alpha, gamma, 2, 1, MatchStatus.COMPLETED),
                match(3L, delta, beta, 2, 1, MatchStatus.COMPLETED)
        ));

        var standings = service.calculate(1L, 10L);

        assertThat(standings).extracting(StandingsResponse::teamName)
                .containsSubsequence("Beta", "Alpha");
    }

    @Test
    @DisplayName("should resolve 3-way head-to-head cycle deterministically regardless of input order")
    void shouldResolveThreeWayCycleDeterministically() {
        var a = registration(1L, "Team A");
        var b = registration(2L, "Team B");
        var c = registration(3L, "Team C");

        List<Match> matches = List.of(
                match(1L, a, b, 1, 0, MatchStatus.COMPLETED),
                match(2L, b, c, 1, 0, MatchStatus.COMPLETED),
                match(3L, c, a, 1, 0, MatchStatus.COMPLETED)
        );
        when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                1L, 10L, RegistrationStatus.APPROVED)).thenReturn(List.of(c, b, a));
        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(matches);

        var reversedInputOrder = service.calculate(1L, 10L);

        when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                1L, 10L, RegistrationStatus.APPROVED)).thenReturn(List.of(a, b, c));

        var naturalInputOrder = service.calculate(1L, 10L);

        assertThat(reversedInputOrder).extracting(StandingsResponse::teamName)
                .containsExactly("Team A", "Team B", "Team C");
        assertThat(naturalInputOrder).extracting(StandingsResponse::teamName)
                .containsExactly("Team A", "Team B", "Team C");
    }

    @Test
    @DisplayName("should resolve 4-way tie via mini-table and recursive 2-way tiebreak")
    void shouldResolveMultiTeamTieViaMiniTableAndRecursiveTiebreak() {
        var a = registration(1L, "Alpha");
        var b = registration(2L, "Beta");
        var c = registration(3L, "Charlie");
        var d = registration(4L, "Delta");
        var f1 = registration(5L, "Filler1");
        var f2 = registration(6L, "Filler2");
        var f3 = registration(7L, "Filler3");

        // Overall for Alpha, Beta, Charlie, Delta: all 10 pts, 3W, +3 GD, 6 GF.
        // Mini-table among {Alpha, Beta, Charlie, Delta}:
        //   Charlie: 7 pts (+3 GD, 4 GF) -> 1st
        //   Alpha:   4 pts (0 GD, 2 GF)  -> tied with Beta in mini-table, beats Beta 1-0 recursively -> 2nd
        //   Beta:    4 pts (0 GD, 2 GF)  -> 3rd
        //   Delta:   1 pt  (-3 GD, 1 GF) -> 4th
        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(List.of(
                match(1L, c, d, 2, 0, MatchStatus.COMPLETED),
                match(2L, c, a, 1, 0, MatchStatus.COMPLETED),
                match(3L, c, b, 1, 1, MatchStatus.COMPLETED),
                match(4L, a, b, 1, 0, MatchStatus.COMPLETED),
                match(5L, a, d, 1, 1, MatchStatus.COMPLETED),
                match(6L, b, d, 1, 0, MatchStatus.COMPLETED),
                match(7L, c, f1, 2, 0, MatchStatus.COMPLETED),
                match(8L, f2, c, 1, 0, MatchStatus.COMPLETED),
                match(9L, f3, c, 1, 0, MatchStatus.COMPLETED),
                match(10L, a, f1, 2, 0, MatchStatus.COMPLETED),
                match(11L, a, f2, 2, 0, MatchStatus.COMPLETED),
                match(12L, f3, a, 1, 0, MatchStatus.COMPLETED),
                match(13L, b, f1, 2, 0, MatchStatus.COMPLETED),
                match(14L, b, f2, 2, 0, MatchStatus.COMPLETED),
                match(15L, f3, b, 1, 0, MatchStatus.COMPLETED),
                match(16L, d, f1, 2, 0, MatchStatus.COMPLETED),
                match(17L, d, f2, 2, 0, MatchStatus.COMPLETED),
                match(18L, d, f3, 1, 0, MatchStatus.COMPLETED)
        ));

        var standings = service.calculate(1L, 10L);

        assertThat(standings).extracting(StandingsResponse::teamName)
                .startsWith("Charlie", "Alpha", "Beta", "Delta");
    }

    @Test
    @DisplayName("should handle partial non-cyclic head-to-head ties transitively")
    void shouldHandlePartialNonCyclicHeadToHeadTransitively() {
        var zeta = registration(1L, "Zeta");
        var alpha = registration(2L, "Alpha");
        var beta = registration(3L, "Beta");
        var f1 = registration(4L, "Filler1");
        var f2 = registration(5L, "Filler2");

        // Zeta, Alpha, Beta all finish with 3 pts, 1W, 0 GD, 1 GF:
        // Zeta beats Alpha 1-0, Alpha beats F1 1-0, F2 beats Zeta 1-0, Beta beats F1 1-0, F2 beats Beta 1-0.
        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(List.of(
                match(1L, zeta, alpha, 1, 0, MatchStatus.COMPLETED),
                match(2L, alpha, f1, 1, 0, MatchStatus.COMPLETED),
                match(3L, f2, zeta, 1, 0, MatchStatus.COMPLETED),
                match(4L, beta, f1, 1, 0, MatchStatus.COMPLETED),
                match(5L, f2, beta, 1, 0, MatchStatus.COMPLETED)
        ));

        var standings = service.calculate(1L, 10L);

        // Overall 3 pts, 1W, 0 GD, 1 GF: F2 (6 pts) > Zeta (H2H 3 pts) > Beta (H2H 0 pts, 0 GD) > Alpha (H2H 0 pts, -1 GD) > F1 (0 pts)
        assertThat(standings).extracting(StandingsResponse::teamName)
                .containsExactly("Filler2", "Zeta", "Beta", "Alpha", "Filler1");
    }

    @Test
    @DisplayName("should sort 40+ teams with multiple 3-way cycles without TimSort contract failure")
    void shouldSortLargeFieldWithMultipleCyclesWithoutTimSortError() {
        List<TeamRegistration> regs = new ArrayList<>();
        for (int i = 1; i <= 42; i++) {
            regs.add(registration((long) i, String.format("Team %02d", i)));
        }

        List<Match> matches = new ArrayList<>();
        long matchId = 1L;
        // 14 disjoint 3-way H2H cycles -> all 42 teams have 3 pts, 1W, 0 GD, 1 GF
        for (int i = 0; i < 42; i += 3) {
            var t1 = regs.get(i);
            var t2 = regs.get(i + 1);
            var t3 = regs.get(i + 2);
            matches.add(match(matchId++, t1, t2, 1, 0, MatchStatus.COMPLETED));
            matches.add(match(matchId++, t2, t3, 1, 0, MatchStatus.COMPLETED));
            matches.add(match(matchId++, t3, t1, 1, 0, MatchStatus.COMPLETED));
        }

        List<TeamRegistration> shuffled = new ArrayList<>(regs);
        Collections.shuffle(shuffled, new Random(42L));

        when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                1L, 10L, RegistrationStatus.APPROVED)).thenReturn(shuffled);
        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(matches);

        var standings = service.calculate(1L, 10L);

        assertThat(standings).hasSize(42);
        for (int i = 0; i < 42; i++) {
            assertThat(standings.get(i).position()).isEqualTo(i + 1);
        }

        // Order must match natural registration input order identically
        when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                1L, 10L, RegistrationStatus.APPROVED)).thenReturn(regs);
        var naturalStandings = service.calculate(1L, 10L);
        assertThat(standings).extracting(StandingsResponse::teamRegistrationId)
                .containsExactlyElementsOf(naturalStandings.stream().map(StandingsResponse::teamRegistrationId).toList());
    }

    @Test
    @DisplayName("should sort Portuguese accented team names alphabetically")
    void shouldSortPortugueseAccentedNamesAlphabetically() {
        var zebra = registration(1L, "Zebra");
        var aguia = registration(2L, "Águia");
        var bola = registration(3L, "Bola");

        when(teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                1L, 10L, RegistrationStatus.APPROVED)).thenReturn(List.of(zebra, aguia, bola));
        when(repository.findCompletedWithScoreByCompetitionAndCategory(1L, 10L, MatchStatus.COMPLETED)).thenReturn(List.of());

        var standings = service.calculate(1L, 10L);

        assertThat(standings).extracting(StandingsResponse::teamName)
                .containsExactly("Águia", "Bola", "Zebra");
    }

    @Test
    @DisplayName("CROSS_GROUP_COMPARATOR should rank by pointsPercentage before raw points for uneven groups")
    void crossGroupComparatorShouldPreferPointsPercentage() {
        var group3Team = new StandingsResponse(2, 10L, 10L, "3-Team Group 2nd", 4, 2, 1, 1, 0, 3, 1, 2, 66.67);
        var group4Team = new StandingsResponse(2, 20L, 20L, "4-Team Group 2nd", 5, 3, 1, 2, 0, 4, 2, 2, 55.56);

        var list = new ArrayList<>(List.of(group4Team, group3Team));
        list.sort(StandingsService.CROSS_GROUP_COMPARATOR);

        assertThat(list).extracting(StandingsResponse::teamRegistrationId).containsExactly(10L, 20L);
    }
}
