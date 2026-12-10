package br.gov.quixada.sports.stage.dto;

import java.util.List;

public record BracketRoundResponse(
        Integer round,
        String roundLabel,
        List<BracketMatchResponse> matches
) {
}
