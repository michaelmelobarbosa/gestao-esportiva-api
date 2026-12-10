package br.gov.quixada.sports.stage.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record BracketUpdateRequest(
        @NotEmpty(message = "Bracket pairings cannot be empty")
        List<@Valid BracketMatchPairing> matches
) {
    public record BracketMatchPairing(
            @NotNull(message = "Match id is required")
            @Positive(message = "Match id must be positive")
            Long matchId,
            @NotNull(message = "Home registration id is required")
            @Positive(message = "Home registration id must be positive")
            Long homeRegistrationId,
            @NotNull(message = "Away registration id is required")
            @Positive(message = "Away registration id must be positive")
            Long awayRegistrationId
    ) {
    }
}
