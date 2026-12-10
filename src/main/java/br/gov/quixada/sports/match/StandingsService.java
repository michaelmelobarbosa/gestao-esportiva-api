package br.gov.quixada.sports.match;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryRepository;
import br.gov.quixada.sports.category.exception.CategoryNotFoundException;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.competition.exception.CompetitionNotFoundException;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.registration.TeamRegistrationRepository;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.exception.InvalidRegistrationException;
import br.gov.quixada.sports.match.dto.StandingsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class StandingsService {

    private static final Locale PT_BR = Locale.of("pt", "BR");

    public static final Comparator<StandingsResponse> CROSS_GROUP_COMPARATOR = createCrossGroupComparator();

    private static final Comparator<StandingRow> OVERALL_COMPARATOR = Comparator
            .comparingInt(StandingRow::points).reversed()
            .thenComparing(Comparator.comparingInt((StandingRow r) -> r.wins).reversed())
            .thenComparing(Comparator.comparingInt(StandingRow::goalDifference).reversed())
            .thenComparing(Comparator.comparingInt((StandingRow r) -> r.goalsFor).reversed());

    private final MatchRepository repository;
    private final CompetitionRepository competitionRepository;
    private final CategoryRepository categoryRepository;
    private final TeamRegistrationRepository teamRegistrationRepository;

    @Transactional(readOnly = true)
    public List<StandingsResponse> calculate(Long competitionId, Long categoryId) {
        Competition competition = competitionRepository.findById(competitionId)
                .orElseThrow(() -> new CompetitionNotFoundException("Competition not found"));
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException("Category not found"));

        if (!category.getCompetition().getId().equals(competition.getId())) {
            throw new InvalidRegistrationException("Category does not belong to the informed competition");
        }

        List<TeamRegistration> participants = teamRegistrationRepository
                .findByCompetitionIdAndCategoryIdAndStatus(
                        competitionId, categoryId, RegistrationStatus.APPROVED);

        List<Match> matches = repository.findCompletedWithScoreByCompetitionAndCategory(
                competitionId, categoryId, MatchStatus.COMPLETED);
        return calculateFromParticipantsAndMatches(participants, matches);
    }

    public List<StandingsResponse> calculateFromParticipantsAndMatches(List<TeamRegistration> participants,
                                                                      List<Match> matches) {
        Map<Long, StandingRow> rows = new LinkedHashMap<>();
        if (participants != null) {
            for (TeamRegistration registration : participants) {
                if (registration != null && registration.getId() != null) {
                    rows.put(registration.getId(), new StandingRow(registration));
                }
            }
        }

        List<Match> validMatches = matches == null
                ? List.of()
                : matches.stream().filter(this::matchValidForStandings).toList();

        for (Match match : validMatches) {
            TeamRegistration home = match.getHomeRegistration();
            TeamRegistration away = match.getAwayRegistration();
            if (home == null || away == null) {
                continue;
            }
            StandingRow homeLine = rows.computeIfAbsent(home.getId(), id -> new StandingRow(home));
            StandingRow awayLine = rows.computeIfAbsent(away.getId(), id -> new StandingRow(away));

            int homeGoals = match.getHomeGoals();
            int awayGoals = match.getAwayGoals();

            homeLine.played++;
            awayLine.played++;
            homeLine.goalsFor += homeGoals;
            homeLine.goalsAgainst += awayGoals;
            awayLine.goalsFor += awayGoals;
            awayLine.goalsAgainst += homeGoals;

            if (homeGoals > awayGoals) {
                homeLine.wins++;
                awayLine.losses++;
            } else if (homeGoals < awayGoals) {
                awayLine.wins++;
                homeLine.losses++;
            } else {
                homeLine.draws++;
                awayLine.draws++;
            }
        }

        List<StandingRow> sorted = sortStandings(new ArrayList<>(rows.values()), validMatches);

        List<StandingsResponse> response = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            StandingRow linha = sorted.get(i);
            response.add(new StandingsResponse(
                    i + 1,
                    linha.registration.getId(),
                    linha.registration.getTeam().getId(),
                    linha.registration.getTeam().getName(),
                    linha.points(),
                    linha.played,
                    linha.wins,
                    linha.draws,
                    linha.losses,
                    linha.goalsFor,
                    linha.goalsAgainst,
                    linha.goalDifference(),
                    linha.pointsPercentage()
            ));
        }
        return response;
    }

    private boolean matchValidForStandings(Match match) {
        return match.getStatus() == MatchStatus.COMPLETED
                && match.getHomeGoals() != null
                && match.getAwayGoals() != null;
    }

    private List<StandingRow> sortStandings(List<StandingRow> rows, List<Match> validMatches) {
        if (rows.size() <= 1) {
            return rows;
        }
        rows.sort(OVERALL_COMPARATOR);
        Comparator<StandingRow> fallbackComparator = createFallbackComparator();

        List<StandingRow> result = new ArrayList<>(rows.size());
        for (List<StandingRow> group : partitionTies(rows, OVERALL_COMPARATOR)) {
            if (group.size() == 1) {
                result.add(group.getFirst());
            } else {
                result.addAll(resolveHeadToHeadTie(group, validMatches, fallbackComparator));
            }
        }
        return result;
    }

    private List<StandingRow> resolveHeadToHeadTie(List<StandingRow> tiedGroup,
                                                   List<Match> validMatches,
                                                   Comparator<StandingRow> fallbackComparator) {
        Set<Long> tiedIds = new HashSet<>(tiedGroup.size());
        Map<Long, HeadToHeadStats> h2hStats = new HashMap<>(tiedGroup.size());
        for (StandingRow row : tiedGroup) {
            Long id = row.registration.getId();
            tiedIds.add(id);
            h2hStats.put(id, new HeadToHeadStats());
        }

        for (Match match : validMatches) {
            Long homeId = match.getHomeRegistration().getId();
            Long awayId = match.getAwayRegistration().getId();
            if (!tiedIds.contains(homeId) || !tiedIds.contains(awayId)) {
                continue;
            }

            int homeGoals = match.getHomeGoals();
            int awayGoals = match.getAwayGoals();
            HeadToHeadStats homeStats = h2hStats.get(homeId);
            HeadToHeadStats awayStats = h2hStats.get(awayId);
            homeStats.goalsFor += homeGoals;
            homeStats.goalsAgainst += awayGoals;
            awayStats.goalsFor += awayGoals;
            awayStats.goalsAgainst += homeGoals;

            if (homeGoals > awayGoals) {
                homeStats.points += 3;
            } else if (homeGoals < awayGoals) {
                awayStats.points += 3;
            } else {
                homeStats.points++;
                awayStats.points++;
            }
        }

        Comparator<StandingRow> h2hComparator = Comparator
                .comparingInt((StandingRow r) -> h2hStats.get(r.registration.getId()).points).reversed()
                .thenComparing(Comparator.comparingInt(
                        (StandingRow r) -> h2hStats.get(r.registration.getId()).goalDifference()).reversed())
                .thenComparing(Comparator.comparingInt(
                        (StandingRow r) -> h2hStats.get(r.registration.getId()).goalsFor).reversed());

        List<StandingRow> sorted = new ArrayList<>(tiedGroup);
        sorted.sort(h2hComparator);

        List<List<StandingRow>> subGroups = partitionTies(sorted, h2hComparator);
        if (subGroups.size() == 1) {
            sorted.sort(fallbackComparator);
            return sorted;
        }

        List<StandingRow> resolved = new ArrayList<>(sorted.size());
        for (List<StandingRow> subGroup : subGroups) {
            if (subGroup.size() == 1) {
                resolved.add(subGroup.getFirst());
            } else {
                resolved.addAll(resolveHeadToHeadTie(subGroup, validMatches, fallbackComparator));
            }
        }
        return resolved;
    }

    private static List<List<StandingRow>> partitionTies(List<StandingRow> sorted,
                                                         Comparator<StandingRow> comparator) {
        List<List<StandingRow>> groups = new ArrayList<>();
        if (sorted.isEmpty()) {
            return groups;
        }
        List<StandingRow> current = new ArrayList<>();
        current.add(sorted.getFirst());
        for (int i = 1; i < sorted.size(); i++) {
            StandingRow row = sorted.get(i);
            if (comparator.compare(current.getFirst(), row) == 0) {
                current.add(row);
            } else {
                groups.add(current);
                current = new ArrayList<>();
                current.add(row);
            }
        }
        groups.add(current);
        return groups;
    }

    private static Comparator<StandingsResponse> createCrossGroupComparator() {
        Collator collator = Collator.getInstance(PT_BR);
        collator.setStrength(Collator.PRIMARY);
        return (a, b) -> {
            int cmp = Double.compare(b.pointsPercentage(), a.pointsPercentage());
            if (cmp != 0) return cmp;
            cmp = Integer.compare(b.points(), a.points());
            if (cmp != 0) return cmp;
            cmp = Integer.compare(b.wins(), a.wins());
            if (cmp != 0) return cmp;
            cmp = Integer.compare(b.goalDifference(), a.goalDifference());
            if (cmp != 0) return cmp;
            cmp = Integer.compare(b.goalsFor(), a.goalsFor());
            if (cmp != 0) return cmp;
            String nameA = a.teamName() != null ? a.teamName() : "";
            String nameB = b.teamName() != null ? b.teamName() : "";
            cmp = collator.compare(nameA, nameB);
            if (cmp != 0) return cmp;
            cmp = nameA.compareToIgnoreCase(nameB);
            if (cmp != 0) return cmp;
            return Comparator.nullsLast(Long::compareTo)
                    .compare(a.teamRegistrationId(), b.teamRegistrationId());
        };
    }

    private static Comparator<StandingRow> createFallbackComparator() {
        Collator collator = Collator.getInstance(PT_BR);
        collator.setStrength(Collator.PRIMARY);
        return (a, b) -> {
            String nameA = a.registration.getTeam().getName();
            String nameB = b.registration.getTeam().getName();
            int cmp = collator.compare(nameA, nameB);
            if (cmp != 0) {
                return cmp;
            }
            cmp = nameA.compareToIgnoreCase(nameB);
            if (cmp != 0) {
                return cmp;
            }
            return Comparator.nullsLast(Long::compareTo)
                    .compare(a.registration.getId(), b.registration.getId());
        };
    }

    private static final class HeadToHeadStats {
        private int points;
        private int goalsFor;
        private int goalsAgainst;

        private int goalDifference() {
            return goalsFor - goalsAgainst;
        }
    }

    private static final class StandingRow {
        private final TeamRegistration registration;
        private int played;
        private int wins;
        private int draws;
        private int losses;
        private int goalsFor;
        private int goalsAgainst;

        private StandingRow(TeamRegistration registration) {
            this.registration = registration;
        }

        private int points() {
            return wins * 3 + draws;
        }

        private int goalDifference() {
            return goalsFor - goalsAgainst;
        }

        private double pointsPercentage() {
            if (played == 0) return 0.0;
            double percentage = (points() / (played * 3.0)) * 100.0;
            return Math.round(percentage * 100.0) / 100.0;
        }
    }
}
