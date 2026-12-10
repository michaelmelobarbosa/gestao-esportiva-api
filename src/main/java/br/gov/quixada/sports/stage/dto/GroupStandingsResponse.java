package br.gov.quixada.sports.stage.dto;

import java.util.List;

public record GroupStandingsResponse(
        Long groupId,
        String code,
        String name,
        List<StageStandingEntryResponse> standings
) {
}
