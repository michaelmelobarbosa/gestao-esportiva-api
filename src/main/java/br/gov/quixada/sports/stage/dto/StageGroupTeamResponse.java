package br.gov.quixada.sports.stage.dto;

public record StageGroupTeamResponse(
        Long teamRegistrationId,
        Long teamId,
        String teamName,
        Integer seed
) {
}
