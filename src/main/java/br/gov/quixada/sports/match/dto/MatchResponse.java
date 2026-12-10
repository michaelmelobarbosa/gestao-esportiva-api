package br.gov.quixada.sports.match.dto;

import br.gov.quixada.sports.match.BracketSlot;
import br.gov.quixada.sports.match.MatchResolutionType;
import br.gov.quixada.sports.match.MatchStatus;
import br.gov.quixada.sports.stage.StageType;

import java.time.LocalDateTime;

public record MatchResponse(
        Long id,
        Integer round,
        LocalDateTime scheduledAt,
        String venue,
        MatchStatus status,
        Integer homeGoals,
        Integer awayGoals,
        Long competitionId,
        String competitionName,
        Long categoryId,
        String categoryName,
        Long homeRegistrationId,
        Long homeTeamId,
        String homeTeamName,
        Long awayRegistrationId,
        Long awayTeamId,
        String awayTeamName,
        String notes,
        LocalDateTime canceledAt,
        Long stageId,
        StageType stageType,
        Long groupId,
        String groupCode,
        Integer bracketPosition,
        boolean thirdPlace,
        Long nextMatchId,
        BracketSlot nextMatchSlot,
        Integer homePenaltyGoals,
        Integer awayPenaltyGoals,
        Long winnerRegistrationId,
        MatchResolutionType resolutionType
) {
}
