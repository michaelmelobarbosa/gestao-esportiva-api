package br.gov.quixada.sports.stage.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record StageGroupsUpdateRequest(
        @NotEmpty(message = "Groups assignment list cannot be empty")
        List<@Valid GroupAssignment> groups
) {
    public record GroupAssignment(
            @NotNull(message = "Group id is required")
            @Positive(message = "Group id must be positive")
            Long groupId,
            @NotEmpty(message = "Group teams cannot be empty")
            List<@NotNull(message = "Team registration id is required") @Positive(message = "Team registration id must be positive") Long> teamRegistrationIds
    ) {
    }
}
