package br.gov.quixada.sports.stage.dto;

import br.gov.quixada.sports.stage.FormatPreset;
import br.gov.quixada.sports.stage.StageConfig;
import br.gov.quixada.sports.stage.StageStatus;
import br.gov.quixada.sports.stage.StageType;

import java.util.List;

public record StageDetailResponse(
        Long id,
        Long competitionId,
        Long categoryId,
        Integer stageOrder,
        String name,
        StageType type,
        FormatPreset formatPreset,
        StageStatus status,
        StageConfig config,
        List<StageGroupResponse> groups
) {
}
