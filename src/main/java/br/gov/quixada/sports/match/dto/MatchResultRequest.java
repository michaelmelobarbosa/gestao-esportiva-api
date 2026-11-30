package br.gov.quixada.sports.match.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record MatchResultRequest(
        @NotNull(message = "Home goals are required")
        @PositiveOrZero(message = "Home goals cannot be negative")
        @Max(value = 999, message = "Home goals cannot exceed 999")
        Integer homeGoals,
        @NotNull(message = "Away goals are required")
        @PositiveOrZero(message = "Away goals cannot be negative")
        @Max(value = 999, message = "Away goals cannot exceed 999")
        Integer awayGoals
) {
}
