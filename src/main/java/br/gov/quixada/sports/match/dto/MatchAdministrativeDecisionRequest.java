package br.gov.quixada.sports.match.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record MatchAdministrativeDecisionRequest(
        @PositiveOrZero(message = "Home goals cannot be negative")
        @Max(value = 999, message = "Home goals cannot exceed 999")
        Integer homeGoals,
        @PositiveOrZero(message = "Away goals cannot be negative")
        @Max(value = 999, message = "Away goals cannot exceed 999")
        Integer awayGoals,
        @PositiveOrZero(message = "Home penalty goals cannot be negative")
        @Max(value = 99, message = "Home penalty goals cannot exceed 99")
        Integer homePenaltyGoals,
        @PositiveOrZero(message = "Away penalty goals cannot be negative")
        @Max(value = 99, message = "Away penalty goals cannot exceed 99")
        Integer awayPenaltyGoals,
        @Positive(message = "Winner registration id must be positive")
        Long winnerRegistrationId,
        @NotBlank(message = "Justification notes are required for administrative decisions")
        @Size(max = 500, message = "Notes must have at most 500 characters")
        String notes
) {
}
