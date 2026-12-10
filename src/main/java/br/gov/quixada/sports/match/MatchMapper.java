package br.gov.quixada.sports.match;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.match.dto.MatchResponse;
import br.gov.quixada.sports.match.dto.MatchSummaryResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface MatchMapper {

    @Mapping(target = "competitionId", expression = "java(resolveCompetitionId(match))")
    @Mapping(target = "competitionName", expression = "java(resolveCompetitionName(match))")
    @Mapping(target = "categoryId", expression = "java(resolveCategoryId(match))")
    @Mapping(target = "categoryName", expression = "java(resolveCategoryName(match))")
    @Mapping(target = "homeRegistrationId", source = "homeRegistration.id")
    @Mapping(target = "homeTeamId", source = "homeRegistration.team.id")
    @Mapping(target = "homeTeamName", source = "homeRegistration.team.name")
    @Mapping(target = "awayRegistrationId", source = "awayRegistration.id")
    @Mapping(target = "awayTeamId", source = "awayRegistration.team.id")
    @Mapping(target = "awayTeamName", source = "awayRegistration.team.name")
    @Mapping(target = "stageId", source = "stage.id")
    @Mapping(target = "stageType", source = "stage.type")
    @Mapping(target = "groupId", source = "group.id")
    @Mapping(target = "groupCode", source = "group.code")
    @Mapping(target = "nextMatchId", source = "nextMatch.id")
    @Mapping(target = "winnerRegistrationId", source = "winnerRegistration.id")
    MatchResponse toResponse(Match match);

    @Mapping(target = "competitionId", expression = "java(resolveCompetitionId(match))")
    @Mapping(target = "categoryId", expression = "java(resolveCategoryId(match))")
    @Mapping(target = "homeTeamId", source = "homeRegistration.team.id")
    @Mapping(target = "homeTeamName", source = "homeRegistration.team.name")
    @Mapping(target = "awayTeamId", source = "awayRegistration.team.id")
    @Mapping(target = "awayTeamName", source = "awayRegistration.team.name")
    @Mapping(target = "stageId", source = "stage.id")
    @Mapping(target = "groupId", source = "group.id")
    @Mapping(target = "groupCode", source = "group.code")
    @Mapping(target = "winnerRegistrationId", source = "winnerRegistration.id")
    MatchSummaryResponse toSummary(Match match);

    default Long resolveCompetitionId(Match match) {
        Competition competition = match.resolveCompetition();
        return competition != null ? competition.getId() : null;
    }

    default String resolveCompetitionName(Match match) {
        Competition competition = match.resolveCompetition();
        return competition != null ? competition.getName() : null;
    }

    default Long resolveCategoryId(Match match) {
        Category category = match.resolveCategory();
        return category != null ? category.getId() : null;
    }

    default String resolveCategoryName(Match match) {
        Category category = match.resolveCategory();
        return category != null ? category.getName() : null;
    }
}
