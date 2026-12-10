package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.match.BracketSlot;
import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.dto.StandingsResponse;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.stage.exception.InvalidStageConfigurationException;
import br.gov.quixada.sports.team.Team;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("KnockoutBracketEngine")
class KnockoutBracketEngineTest {

    private final KnockoutBracketEngine engine = new KnockoutBracketEngine();

    @Test
    @DisplayName("should build 8-team bracket with 3 rounds, nextMatch wiring, and 3rd place loser wiring")
    void shouldBuildEightTeamBracketWithThirdPlace() {
        var stage = Stage.builder().id(1L).type(StageType.KNOCKOUT).status(StageStatus.DRAFT).build();

        List<List<Match>> roundsDescending = engine.buildBracketSkeleton(stage, 8, true);

        assertThat(roundsDescending).hasSize(3);
        var finalRound = roundsDescending.get(0);
        var semiRound = roundsDescending.get(1);
        var quarterRound = roundsDescending.get(2);

        assertThat(finalRound).hasSize(2);
        Match finalMatch = finalRound.get(0);
        Match thirdPlace = finalRound.get(1);
        assertThat(finalMatch.getRound()).isEqualTo(3);
        assertThat(finalMatch.isThirdPlace()).isFalse();
        assertThat(thirdPlace.getRound()).isEqualTo(3);
        assertThat(thirdPlace.isThirdPlace()).isTrue();

        assertThat(semiRound).hasSize(2);
        assertThat(semiRound.get(0).getNextMatch()).isSameAs(finalMatch);
        assertThat(semiRound.get(0).getNextMatchSlot()).isEqualTo(BracketSlot.HOME);
        assertThat(semiRound.get(0).getLoserNextMatch()).isSameAs(thirdPlace);
        assertThat(semiRound.get(0).getLoserNextMatchSlot()).isEqualTo(BracketSlot.HOME);

        assertThat(semiRound.get(1).getNextMatch()).isSameAs(finalMatch);
        assertThat(semiRound.get(1).getNextMatchSlot()).isEqualTo(BracketSlot.AWAY);
        assertThat(semiRound.get(1).getLoserNextMatch()).isSameAs(thirdPlace);
        assertThat(semiRound.get(1).getLoserNextMatchSlot()).isEqualTo(BracketSlot.AWAY);

        assertThat(quarterRound).hasSize(4);
        assertThat(quarterRound.get(0).getNextMatch()).isSameAs(semiRound.get(0));
        assertThat(quarterRound.get(0).getNextMatchSlot()).isEqualTo(BracketSlot.HOME);
        assertThat(quarterRound.get(1).getNextMatch()).isSameAs(semiRound.get(0));
        assertThat(quarterRound.get(1).getNextMatchSlot()).isEqualTo(BracketSlot.AWAY);
        assertThat(quarterRound.get(2).getNextMatch()).isSameAs(semiRound.get(1));
        assertThat(quarterRound.get(2).getNextMatchSlot()).isEqualTo(BracketSlot.HOME);
        assertThat(quarterRound.get(3).getNextMatch()).isSameAs(semiRound.get(1));
        assertThat(quarterRound.get(3).getNextMatchSlot()).isEqualTo(BracketSlot.AWAY);
    }

    @Test
    @DisplayName("should reject non-power-of-2 bracket sizes")
    void shouldRejectNonPowerOfTwoBracket() {
        var stage = Stage.builder().id(1L).type(StageType.KNOCKOUT).status(StageStatus.DRAFT).build();

        assertThatThrownBy(() -> engine.buildBracketSkeleton(stage, 6, false))
                .isInstanceOf(InvalidStageConfigurationException.class);
        assertThatThrownBy(() -> engine.buildBracketSkeleton(stage, 1, false))
                .isInstanceOf(InvalidStageConfigurationException.class);
    }

    @Test
    @DisplayName("should seed 4 symmetric groups into classic cross-group quarters separating same-group teams into opposite halves")
    void shouldSeedClassicCrossGroupQuarters() {
        List<KnockoutBracketEngine.GroupStandingEntry> entries = List.of(
                groupEntry(1L, "A", 1, 101L, 102L),
                groupEntry(2L, "B", 2, 201L, 202L),
                groupEntry(3L, "C", 3, 301L, 302L),
                groupEntry(4L, "D", 4, 401L, 402L)
        );
        var config = StageConfig.groupStage(false, 4, 2, 0, 8, "CROSS_GROUP_CLASSIC");

        var pairings = engine.seedPlayoffsFromGroups(entries, config);

        assertThat(pairings).hasSize(4);
        // Left half: 1A vs 2B, 1C vs 2D
        assertThat(pairings.get(0).home().getId()).isEqualTo(101L);
        assertThat(pairings.get(0).away().getId()).isEqualTo(202L);
        assertThat(pairings.get(1).home().getId()).isEqualTo(301L);
        assertThat(pairings.get(1).away().getId()).isEqualTo(402L);
        // Right half: 1B vs 2A, 1D vs 2C
        assertThat(pairings.get(2).home().getId()).isEqualTo(201L);
        assertThat(pairings.get(2).away().getId()).isEqualTo(102L);
        assertThat(pairings.get(3).home().getId()).isEqualTo(401L);
        assertThat(pairings.get(3).away().getId()).isEqualTo(302L);
    }

    @Test
    @DisplayName("should seed 3 groups + 2 wildcards into 8-team bracket avoiding same-group Round 1 clashes")
    void shouldSeedWildcardsAndAvoidSameGroupClashes() {
        var entries = List.of(
                groupEntryWithWildcard(1L, "A", 1, 101L, 102L, 103L, 90.0),
                groupEntryWithWildcard(2L, "B", 2, 201L, 202L, 203L, 66.67),
                groupEntryWithWildcard(3L, "C", 3, 301L, 302L, 303L, 33.33)
        );
        var config = StageConfig.groupStage(false, 3, 2, 2, 8, "OVERALL_RANKING");

        var pairings = engine.seedPlayoffsFromGroups(entries, config);

        assertThat(pairings).hasSize(4);
        List<Long> selectedIds = new ArrayList<>();
        for (var p : pairings) {
            selectedIds.add(p.home().getId());
            selectedIds.add(p.away().getId());
            // Ensure no Round 1 matchup pairs two teams from the same group
            long homeGroup = p.home().getId() / 100;
            long awayGroup = p.away().getId() / 100;
            assertThat(homeGroup).isNotEqualTo(awayGroup);
        }
        // Top 2 wildcards are 103 (90%) and 203 (66.67%), excluding 303 (33.33%)
        assertThat(selectedIds).containsExactlyInAnyOrder(101L, 102L, 201L, 202L, 301L, 302L, 103L, 203L);
    }

    private KnockoutBracketEngine.GroupStandingEntry groupEntry(Long groupId,
                                                              String code,
                                                              int order,
                                                              Long firstId,
                                                              Long secondId) {
        var group = StageGroup.builder().id(groupId).code(code).name("Group " + code).groupOrder(order).build();
        var first = reg(firstId, code + "1");
        var second = reg(secondId, code + "2");
        var s1 = new StandingsResponse(1, firstId, firstId, code + "1", 9, 3, 3, 0, 0, 6, 1, 5, 100.0);
        var s2 = new StandingsResponse(2, secondId, secondId, code + "2", 6, 3, 2, 0, 1, 4, 2, 2, 66.67);
        return new KnockoutBracketEngine.GroupStandingEntry(group, List.of(first, second), List.of(s1, s2));
    }

    private KnockoutBracketEngine.GroupStandingEntry groupEntryWithWildcard(Long groupId,
                                                                          String code,
                                                                          int order,
                                                                          Long firstId,
                                                                          Long secondId,
                                                                          Long thirdId,
                                                                          double thirdPct) {
        var group = StageGroup.builder().id(groupId).code(code).name("Group " + code).groupOrder(order).build();
        var r1 = reg(firstId, code + "1");
        var r2 = reg(secondId, code + "2");
        var r3 = reg(thirdId, code + "3");
        var s1 = new StandingsResponse(1, firstId, firstId, code + "1", 9, 3, 3, 0, 0, 6, 1, 5, 100.0);
        var s2 = new StandingsResponse(2, secondId, secondId, code + "2", 6, 3, 2, 0, 1, 4, 2, 2, 66.67);
        var s3 = new StandingsResponse(3, thirdId, thirdId, code + "3", 3, 3, 1, 0, 2, 2, 3, -1, thirdPct);
        return new KnockoutBracketEngine.GroupStandingEntry(group, List.of(r1, r2, r3), List.of(s1, s2, s3));
    }

    private TeamRegistration reg(Long id, String name) {
        return TeamRegistration.builder()
                .id(id)
                .team(Team.builder().id(id).name(name).build())
                .build();
    }
}
