package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryRepository;
import br.gov.quixada.sports.category.exception.CategoryNotFoundException;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.competition.exception.CompetitionNotFoundException;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.TeamRegistrationRepository;
import br.gov.quixada.sports.registration.exception.InvalidRegistrationException;
import br.gov.quixada.sports.stage.dto.FormatSuggestionItem;
import br.gov.quixada.sports.stage.dto.FormatSuggestionsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class FormatSuggestionService {

    private final CompetitionRepository competitionRepository;
    private final CategoryRepository categoryRepository;
    private final TeamRegistrationRepository teamRegistrationRepository;

    @Transactional(readOnly = true)
    public FormatSuggestionsResponse suggest(Long competitionId, Long categoryId) {
        Competition competition = competitionRepository.findById(competitionId)
                .orElseThrow(() -> new CompetitionNotFoundException("Competition not found"));
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException("Category not found"));

        if (!category.getCompetition().getId().equals(competition.getId())) {
            throw new InvalidRegistrationException("Category does not belong to the informed competition");
        }

        int approvedTeams = (int) teamRegistrationRepository.countByCompetitionIdAndCategoryIdAndStatus(
                competitionId, categoryId, RegistrationStatus.APPROVED);

        List<FormatSuggestionItem> suggestions = buildSuggestions(approvedTeams);
        return new FormatSuggestionsResponse(competitionId, categoryId, approvedTeams, suggestions);
    }

    private List<FormatSuggestionItem> buildSuggestions(int n) {
        if (n < 2) {
            return List.of();
        }

        List<FormatSuggestionItem> items = new ArrayList<>();

        if (n <= 5) {
            items.add(buildRoundRobinSuggestion(n, true, false));
            if (n == 4) {
                items.add(buildKnockoutCupSuggestion(n, false, false));
            }
            return List.copyOf(items);
        }

        if (n <= 11) {
            items.add(buildGroupsAndPlayoffsSuggestion(n, 2, 2, 4, true, false));
            if (n == 8) {
                items.add(buildKnockoutCupSuggestion(n, false, false));
            }
            items.add(buildRoundRobinSuggestion(n, false, false));
            return List.copyOf(items);
        }

        if (n <= 15) {
            items.add(buildGroupsAndPlayoffsSuggestion(n, 4, 2, 8, true, false));
            items.add(buildGroupsAndPlayoffsSuggestion(n, 3, 2, 8, false, false));
            if (n <= 12) {
                items.add(buildRoundRobinSuggestion(n, false, false));
            }
            return List.copyOf(items);
        }

        if (n <= 23) {
            items.add(buildGroupsAndPlayoffsSuggestion(n, 4, 2, 8, true, false));
            if (n == 16) {
                items.add(buildKnockoutCupSuggestion(n, false, false));
            }
            return List.copyOf(items);
        }

        items.add(buildGroupsAndPlayoffsSuggestion(n, 8, 2, 16, true, false));
        if (n <= 31) {
            items.add(buildGroupsAndPlayoffsSuggestion(n, 6, 2, 16, false, false));
        }
        if (KnockoutBracketEngine.isExactPowerOfTwo(n)) {
            items.add(buildKnockoutCupSuggestion(n, false, false));
        }
        return List.copyOf(items);
    }

    private FormatSuggestionItem buildRoundRobinSuggestion(int n, boolean recommended, boolean doubleRoundRobin) {
        int singleMatches = n * (n - 1) / 2;
        int singleRounds = (n % 2 == 0) ? (n - 1) : n;
        int totalMatches = doubleRoundRobin ? singleMatches * 2 : singleMatches;
        int totalRounds = doubleRoundRobin ? singleRounds * 2 : singleRounds;

        return new FormatSuggestionItem(
                FormatPreset.ROUND_ROBIN,
                recommended,
                "Round-Robin League",
                "All " + n + " teams play each other in a single standings table.",
                totalMatches,
                totalRounds,
                StageConfig.roundRobin(doubleRoundRobin)
        );
    }

    private FormatSuggestionItem buildKnockoutCupSuggestion(int n, boolean recommended, boolean thirdPlaceMatch) {
        int rounds = Integer.numberOfTrailingZeros(n);
        int totalMatches = (n - 1) + (thirdPlaceMatch && rounds >= 2 ? 1 : 0);

        return new FormatSuggestionItem(
                FormatPreset.KNOCKOUT_CUP,
                recommended,
                "Knockout Cup (" + n + " teams)",
                "Single-elimination bracket across " + rounds + " rounds until the final.",
                totalMatches,
                rounds,
                StageConfig.knockout(n, thirdPlaceMatch)
        );
    }

    private FormatSuggestionItem buildGroupsAndPlayoffsSuggestion(int n,
                                                                  int groupCount,
                                                                  int qualifiersPerGroup,
                                                                  int playoffSize,
                                                                  boolean recommended,
                                                                  boolean thirdPlaceMatch) {
        int baseSize = n / groupCount;
        int remainder = n % groupCount;

        int groupMatches = 0;
        int maxGroupRounds = 0;
        for (int g = 0; g < groupCount; g++) {
            int size = baseSize + (g < remainder ? 1 : 0);
            groupMatches += size * (size - 1) / 2;
            int rounds = (size % 2 == 0) ? (size - 1) : size;
            if (rounds > maxGroupRounds) {
                maxGroupRounds = rounds;
            }
        }

        int wildcards = playoffSize - (groupCount * qualifiersPerGroup);
        int knockoutRounds = Integer.numberOfTrailingZeros(playoffSize);
        int knockoutMatches = (playoffSize - 1) + (thirdPlaceMatch && knockoutRounds >= 2 ? 1 : 0);

        String seedingRule = (wildcards == 0 && groupCount % 2 == 0 && qualifiersPerGroup == 2)
                ? "CROSS_GROUP_CLASSIC"
                : "OVERALL_RANKING";

        String description = groupCount + " balanced groups, top " + qualifiersPerGroup + " per group"
                + (wildcards > 0 ? " + " + wildcards + " best wildcard(s)" : "")
                + " advance to " + playoffSize + "-team playoffs.";

        return new FormatSuggestionItem(
                FormatPreset.GROUPS_AND_PLAYOFFS,
                recommended,
                groupCount + " Groups + " + playoffSize + "-Team Playoffs",
                description,
                groupMatches + knockoutMatches,
                maxGroupRounds + knockoutRounds,
                StageConfig.groupStage(false, groupCount, qualifiersPerGroup, wildcards, playoffSize, seedingRule)
        );
    }
}
