package br.gov.quixada.sports.stage.dto;

import br.gov.quixada.sports.match.dto.StandingsResponse;
import br.gov.quixada.sports.stage.StageType;

import java.util.List;

public record StageStandingsResponse(
        Long stageId,
        StageType stageType,
        List<GroupStandingsResponse> groups,
        List<StandingsResponse> standings
) {
}
