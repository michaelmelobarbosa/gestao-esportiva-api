package br.gov.quixada.sports.stage;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record StageConfig(
        Boolean doubleRoundRobin,
        Integer groupCount,
        Integer qualifiersPerGroup,
        Integer wildcardsCount,
        Integer playoffSize,
        Boolean thirdPlaceMatch,
        Boolean twoLegged,
        String seedingRule
) {
    public static StageConfig roundRobin(boolean doubleRoundRobin) {
        return new StageConfig(doubleRoundRobin, null, null, null, null, null, null, null);
    }

    public static StageConfig groupStage(boolean doubleRoundRobin,
                                         int groupCount,
                                         int qualifiersPerGroup,
                                         int wildcardsCount,
                                         int playoffSize,
                                         String seedingRule) {
        return new StageConfig(
                doubleRoundRobin,
                groupCount,
                qualifiersPerGroup,
                wildcardsCount,
                playoffSize,
                null,
                null,
                seedingRule
        );
    }

    public static StageConfig knockout(int playoffSize, boolean thirdPlaceMatch) {
        return new StageConfig(null, null, null, null, playoffSize, thirdPlaceMatch, false, null);
    }

    public boolean isDoubleRoundRobin() {
        return Boolean.TRUE.equals(doubleRoundRobin);
    }

    public boolean isThirdPlaceMatch() {
        return Boolean.TRUE.equals(thirdPlaceMatch);
    }
}
