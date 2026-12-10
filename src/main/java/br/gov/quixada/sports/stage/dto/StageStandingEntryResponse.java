package br.gov.quixada.sports.stage.dto;

import br.gov.quixada.sports.match.dto.StandingsResponse;

public record StageStandingEntryResponse(
        StandingsResponse standing,
        boolean qualified,
        String qualificationType
) {
}
