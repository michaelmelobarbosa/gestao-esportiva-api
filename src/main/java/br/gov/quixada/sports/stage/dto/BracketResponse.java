package br.gov.quixada.sports.stage.dto;

import br.gov.quixada.sports.stage.StageStatus;

import java.util.List;

public record BracketResponse(
        Long stageId,
        StageStatus status,
        boolean thirdPlaceMatch,
        BracketTeamSlotResponse champion,
        BracketTeamSlotResponse runnerUp,
        BracketTeamSlotResponse thirdPlace,
        List<BracketRoundResponse> rounds
) {
}
