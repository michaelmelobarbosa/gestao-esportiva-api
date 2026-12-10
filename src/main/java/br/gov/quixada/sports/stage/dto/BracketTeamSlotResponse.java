package br.gov.quixada.sports.stage.dto;

public record BracketTeamSlotResponse(
        Long teamRegistrationId,
        Long teamId,
        String teamName
) {
}
