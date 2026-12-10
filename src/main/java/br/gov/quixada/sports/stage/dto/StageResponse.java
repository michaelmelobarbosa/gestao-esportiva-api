package br.gov.quixada.sports.stage.dto;

import br.gov.quixada.sports.stage.FormatPreset;
import br.gov.quixada.sports.stage.StageConfig;
import br.gov.quixada.sports.stage.StageStatus;
import br.gov.quixada.sports.stage.StageType;

import java.time.LocalDateTime;

public record StageResponse(
        Long id,
        Integer stageOrder,
        String name,
        StageType type,
        FormatPreset formatPreset,
        StageStatus status,
        StageConfig config,
        LocalDateTime canceledAt
) {
}
