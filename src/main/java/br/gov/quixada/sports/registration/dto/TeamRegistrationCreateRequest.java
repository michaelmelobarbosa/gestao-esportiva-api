package br.gov.quixada.sports.registration.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record TeamRegistrationCreateRequest(
        @NotNull(message = "Competition is required")
        @Positive(message = "Competition ID must be positive")
        Long competitionId,
        @NotNull(message = "Category is required")
        @Positive(message = "Category ID must be positive")
        Long categoryId,
        @NotNull(message = "Team is required")
        @Positive(message = "Team ID must be positive")
        Long teamId,
        @Size(max = 500, message = "Notes must have at most 500 characters")
        String notes
) {
}
