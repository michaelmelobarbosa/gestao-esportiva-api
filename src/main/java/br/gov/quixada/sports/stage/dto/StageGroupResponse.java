package br.gov.quixada.sports.stage.dto;

import java.util.List;

public record StageGroupResponse(
        Long id,
        String code,
        String name,
        Integer groupOrder,
        List<StageGroupTeamResponse> teams
) {
}
