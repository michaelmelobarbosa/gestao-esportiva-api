package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryRepository;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.TeamRegistrationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("FormatSuggestionService")
class FormatSuggestionServiceTest {

    @Mock
    private CompetitionRepository competitionRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private TeamRegistrationRepository teamRegistrationRepository;

    private FormatSuggestionService service;

    @BeforeEach
    void setUp() {
        service = new FormatSuggestionService(competitionRepository, categoryRepository, teamRegistrationRepository);
        var competition = Competition.builder().id(1L).name("Quixadá Cup").build();
        var category = Category.builder().id(10L).name("Adulto").competition(competition).build();
        when(competitionRepository.findById(1L)).thenReturn(Optional.of(competition));
        when(categoryRepository.findById(10L)).thenReturn(Optional.of(category));
    }

    private void stubApprovedCount(long count) {
        when(teamRegistrationRepository.countByCompetitionIdAndCategoryIdAndStatus(
                1L, 10L, RegistrationStatus.APPROVED)).thenReturn(count);
    }

    @Test
    @DisplayName("should return empty suggestions when fewer than 2 teams are approved")
    void shouldReturnEmptyWhenFewerThanTwoTeams() {
        stubApprovedCount(1L);
        var response = service.suggest(1L, 10L);
        assertThat(response.approvedTeams()).isEqualTo(1);
        assertThat(response.suggestions()).isEmpty();
    }

    @Test
    @DisplayName("should recommend ROUND_ROBIN and suggest KNOCKOUT_CUP for 4 teams")
    void shouldSuggestFor4Teams() {
        stubApprovedCount(4L);
        var response = service.suggest(1L, 10L);

        assertThat(response.suggestions()).hasSize(2);
        assertThat(response.suggestions().get(0).preset()).isEqualTo(FormatPreset.ROUND_ROBIN);
        assertThat(response.suggestions().get(0).recommended()).isTrue();
        assertThat(response.suggestions().get(0).totalMatches()).isEqualTo(6);

        assertThat(response.suggestions().get(1).preset()).isEqualTo(FormatPreset.KNOCKOUT_CUP);
        assertThat(response.suggestions().get(1).totalMatches()).isEqualTo(3);
        assertThat(response.suggestions().get(1).totalRounds()).isEqualTo(2);
    }

    @Test
    @DisplayName("should recommend GROUPS_AND_PLAYOFFS (2x3) without KNOCKOUT_CUP for non-power-of-2 6 teams")
    void shouldSuggestFor6Teams() {
        stubApprovedCount(6L);
        var response = service.suggest(1L, 10L);

        assertThat(response.suggestions())
                .noneMatch(item -> item.preset() == FormatPreset.KNOCKOUT_CUP);
        var primary = response.suggestions().getFirst();
        assertThat(primary.preset()).isEqualTo(FormatPreset.GROUPS_AND_PLAYOFFS);
        assertThat(primary.recommended()).isTrue();
        assertThat(primary.config().groupCount()).isEqualTo(2);
        assertThat(primary.config().playoffSize()).isEqualTo(4);
        assertThat(primary.totalMatches()).isEqualTo(9); // 2*3 group matches + 3 playoff matches
    }

    @Test
    @DisplayName("should suggest GROUPS_AND_PLAYOFFS, KNOCKOUT_CUP, and ROUND_ROBIN for 8 teams")
    void shouldSuggestFor8Teams() {
        stubApprovedCount(8L);
        var response = service.suggest(1L, 10L);

        assertThat(response.suggestions()).extracting(s -> s.preset())
                .containsExactly(FormatPreset.GROUPS_AND_PLAYOFFS, FormatPreset.KNOCKOUT_CUP, FormatPreset.ROUND_ROBIN);
        assertThat(response.suggestions().get(0).totalMatches()).isEqualTo(15); // 2*6 + 3
        assertThat(response.suggestions().get(1).totalMatches()).isEqualTo(7);
        assertThat(response.suggestions().get(1).totalRounds()).isEqualTo(3);
    }

    @Test
    @DisplayName("should suggest wildcards option alongside 4 groups for 12 teams")
    void shouldSuggestFor12Teams() {
        stubApprovedCount(12L);
        var response = service.suggest(1L, 10L);

        var primary = response.suggestions().get(0);
        assertThat(primary.config().groupCount()).isEqualTo(4);
        assertThat(primary.config().wildcardsCount()).isZero();
        assertThat(primary.totalMatches()).isEqualTo(19); // 4*3 + 7

        var wildcardAlt = response.suggestions().get(1);
        assertThat(wildcardAlt.config().groupCount()).isEqualTo(3);
        assertThat(wildcardAlt.config().wildcardsCount()).isEqualTo(2);
        assertThat(wildcardAlt.config().playoffSize()).isEqualTo(8);
    }

    @Test
    @DisplayName("should suggest 4 groups + 8-team playoffs and 16-team KNOCKOUT_CUP for 16 teams")
    void shouldSuggestFor16Teams() {
        stubApprovedCount(16L);
        var response = service.suggest(1L, 10L);

        assertThat(response.suggestions()).hasSize(2);
        assertThat(response.suggestions().get(0).totalMatches()).isEqualTo(31); // 4*6 + 7
        assertThat(response.suggestions().get(1).preset()).isEqualTo(FormatPreset.KNOCKOUT_CUP);
        assertThat(response.suggestions().get(1).totalMatches()).isEqualTo(15);
    }

    @Test
    @DisplayName("should suggest 8 groups + 16-team playoffs and 32-team KNOCKOUT_CUP for 32 teams")
    void shouldSuggestFor32Teams() {
        stubApprovedCount(32L);
        var response = service.suggest(1L, 10L);

        assertThat(response.suggestions()).hasSize(2);
        assertThat(response.suggestions().get(0).config().groupCount()).isEqualTo(8);
        assertThat(response.suggestions().get(0).config().playoffSize()).isEqualTo(16);
        assertThat(response.suggestions().get(0).totalMatches()).isEqualTo(63); // 8*6 + 15
        assertThat(response.suggestions().get(1).preset()).isEqualTo(FormatPreset.KNOCKOUT_CUP);
        assertThat(response.suggestions().get(1).totalMatches()).isEqualTo(31);
        assertThat(response.suggestions().get(1).totalRounds()).isEqualTo(5);
    }
}
