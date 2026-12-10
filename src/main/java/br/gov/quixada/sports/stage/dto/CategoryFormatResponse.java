package br.gov.quixada.sports.stage.dto;

import br.gov.quixada.sports.stage.FormatPreset;

import java.util.List;

public record CategoryFormatResponse(
        Long competitionId,
        Long categoryId,
        FormatPreset preset,
        List<StageResponse> stages
) {
}
