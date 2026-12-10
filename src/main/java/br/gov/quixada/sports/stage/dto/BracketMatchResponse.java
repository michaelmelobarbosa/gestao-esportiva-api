package br.gov.quixada.sports.stage.dto;

import br.gov.quixada.sports.match.BracketSlot;
import br.gov.quixada.sports.match.MatchResolutionType;
import br.gov.quixada.sports.match.MatchStatus;

import java.time.LocalDateTime;

public record BracketMatchResponse(
        Long matchId,
        Integer round,
        Integer bracketPosition,
        boolean thirdPlace,
        MatchStatus status,
        LocalDateTime scheduledAt,
        String venue,
        BracketTeamSlotResponse home,
        BracketTeamSlotResponse away,
        Integer homeGoals,
        Integer awayGoals,
        Integer homePenaltyGoals,
        Integer awayPenaltyGoals,
        Long winnerRegistrationId,
        MatchResolutionType resolutionType,
        Long nextMatchId,
        BracketSlot nextMatchSlot,
        String notes
) {
}
