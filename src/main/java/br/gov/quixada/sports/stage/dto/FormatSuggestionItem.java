package br.gov.quixada.sports.stage.dto;

import br.gov.quixada.sports.stage.FormatPreset;
import br.gov.quixada.sports.stage.StageConfig;

public record FormatSuggestionItem(
        FormatPreset preset,
        boolean recommended,
        String title,
        String description,
        int totalMatches,
        int totalRounds,
        StageConfig config
) {
}
