package br.gov.quixada.sports.stage.dto;

import br.gov.quixada.sports.stage.FormatPreset;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CategoryFormatConfigureRequest(
        @NotNull(message = "Format preset is required")
        FormatPreset preset,
        Boolean doubleRoundRobin,
        @Min(value = 2, message = "Group count must be at least 2")
        @Max(value = 16, message = "Group count cannot exceed 16")
        Integer groupCount,
        @Min(value = 1, message = "Qualifiers per group must be at least 1")
        @Max(value = 8, message = "Qualifiers per group cannot exceed 8")
        Integer qualifiersPerGroup,
        Integer playoffSize,
        Boolean thirdPlaceMatch,
        Boolean autoDraw
) {
}
