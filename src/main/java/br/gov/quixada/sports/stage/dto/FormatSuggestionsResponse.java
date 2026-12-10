package br.gov.quixada.sports.stage.dto;

import java.util.List;

public record FormatSuggestionsResponse(
        Long competitionId,
        Long categoryId,
        int approvedTeams,
        List<FormatSuggestionItem> suggestions
) {
}
