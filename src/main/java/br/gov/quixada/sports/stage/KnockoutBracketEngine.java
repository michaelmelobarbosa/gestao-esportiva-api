package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.match.BracketSlot;
import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.MatchStatus;
import br.gov.quixada.sports.match.StandingsService;
import br.gov.quixada.sports.match.dto.StandingsResponse;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.stage.exception.InvalidStageConfigurationException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class KnockoutBracketEngine {

    public record GroupStandingEntry(
            StageGroup group,
            List<TeamRegistration> orderedRegistrations,
            List<StandingsResponse> standings
    ) {
    }

    public record BracketPairing(TeamRegistration home, TeamRegistration away) {
    }

    public static boolean isExactPowerOfTwo(int n) {
        return n >= 2 && (n & (n - 1)) == 0;
    }

    /**
     * Builds the complete knockout bracket skeleton ordered from the final round down to Round 1,
     * so each round can be persisted in FK-safe order before linking the previous round to it.
     */
    public List<List<Match>> buildBracketSkeleton(Stage knockoutStage, int playoffSize, boolean thirdPlaceMatch) {
        if (!isExactPowerOfTwo(playoffSize)) {
            throw new InvalidStageConfigurationException(
                    "Knockout bracket size must be a power of 2 (4, 8, 16, 32...)");
        }

        int totalRounds = Integer.numberOfTrailingZeros(playoffSize);
        List<List<Match>> roundsDescending = new ArrayList<>(totalRounds);

        Match finalMatch = Match.builder()
                .stage(knockoutStage)
                .round(totalRounds)
                .bracketPosition(1)
                .thirdPlace(false)
                .status(MatchStatus.SCHEDULED)
                .build();

        Match thirdPlaceMatchEntity = null;
        List<Match> finalRound = new ArrayList<>(2);
        finalRound.add(finalMatch);

        if (thirdPlaceMatch && totalRounds >= 2) {
            thirdPlaceMatchEntity = Match.builder()
                    .stage(knockoutStage)
                    .round(totalRounds)
                    .bracketPosition(2)
                    .thirdPlace(true)
                    .status(MatchStatus.SCHEDULED)
                    .build();
            finalRound.add(thirdPlaceMatchEntity);
        }
        roundsDescending.add(List.copyOf(finalRound));

        List<Match> nextRoundMainMatches = List.of(finalMatch);
        for (int round = totalRounds - 1; round >= 1; round--) {
            int matchCount = nextRoundMainMatches.size() * 2;
            List<Match> currentRound = new ArrayList<>(matchCount);
            for (int pos = 1; pos <= matchCount; pos++) {
                Match nextMatch = nextRoundMainMatches.get((pos - 1) / 2);
                BracketSlot nextSlot = (pos % 2 == 1) ? BracketSlot.HOME : BracketSlot.AWAY;

                Match.MatchBuilder builder = Match.builder()
                        .stage(knockoutStage)
                        .round(round)
                        .bracketPosition(pos)
                        .thirdPlace(false)
                        .status(MatchStatus.SCHEDULED)
                        .nextMatch(nextMatch)
                        .nextMatchSlot(nextSlot);

                if (round == totalRounds - 1 && thirdPlaceMatchEntity != null) {
                    builder.loserNextMatch(thirdPlaceMatchEntity)
                            .loserNextMatchSlot(pos == 1 ? BracketSlot.HOME : BracketSlot.AWAY);
                }

                currentRound.add(builder.build());
            }
            roundsDescending.add(List.copyOf(currentRound));
            nextRoundMainMatches = currentRound;
        }

        return List.copyOf(roundsDescending);
    }

    public String roundLabel(int round, int totalRounds, boolean thirdPlace) {
        if (thirdPlace) {
            return "THIRD_PLACE";
        }
        int teamsInRound = 1 << Math.max(1, totalRounds - round + 1);
        return switch (teamsInRound) {
            case 2 -> "FINAL";
            case 4 -> "SEMI_FINALS";
            case 8 -> "QUARTER_FINALS";
            case 16 -> "ROUND_OF_16";
            case 32 -> "ROUND_OF_32";
            default -> "ROUND_OF_" + teamsInRound;
        };
    }

    public List<BracketPairing> seedPlayoffsFromGroups(List<GroupStandingEntry> groupEntries, StageConfig groupConfig) {
        int groupCount = groupConfig.groupCount() != null ? groupConfig.groupCount() : groupEntries.size();
        int qualifiersPerGroup = groupConfig.qualifiersPerGroup() != null ? groupConfig.qualifiersPerGroup() : 2;
        int wildcardsCount = groupConfig.wildcardsCount() != null ? groupConfig.wildcardsCount() : 0;
        int playoffSize = groupConfig.playoffSize() != null
                ? groupConfig.playoffSize()
                : groupCount * qualifiersPerGroup + wildcardsCount;

        if (wildcardsCount == 0 && groupCount % 2 == 0 && qualifiersPerGroup == 2
                && playoffSize == groupCount * 2) {
            return buildClassicCrossGroupPairings(groupEntries);
        }

        return buildOverallSeededPairings(groupEntries, qualifiersPerGroup, wildcardsCount, playoffSize);
    }

    private List<BracketPairing> buildClassicCrossGroupPairings(List<GroupStandingEntry> groupEntries) {
        List<GroupStandingEntry> orderedGroups = groupEntries.stream()
                .sorted(Comparator.comparing(e -> e.group().getGroupOrder()))
                .toList();

        int groupCount = orderedGroups.size();
        List<BracketPairing> leftHalf = new ArrayList<>(groupCount / 2);
        List<BracketPairing> rightHalf = new ArrayList<>(groupCount / 2);

        for (int i = 0; i < groupCount; i += 2) {
            GroupStandingEntry evenGroup = orderedGroups.get(i);
            GroupStandingEntry oddGroup = orderedGroups.get(i + 1);
            leftHalf.add(new BracketPairing(
                    evenGroup.orderedRegistrations().get(0),
                    oddGroup.orderedRegistrations().get(1)
            ));
            rightHalf.add(new BracketPairing(
                    oddGroup.orderedRegistrations().get(0),
                    evenGroup.orderedRegistrations().get(1)
            ));
        }

        List<BracketPairing> pairings = new ArrayList<>(groupCount);
        pairings.addAll(leftHalf);
        pairings.addAll(rightHalf);
        return List.copyOf(pairings);
    }

    private record SeededQualifier(
            TeamRegistration registration,
            Long groupId,
            int groupRank,
            StandingsResponse standing
    ) {
    }

    private List<BracketPairing> buildOverallSeededPairings(List<GroupStandingEntry> groupEntries,
                                                            int qualifiersPerGroup,
                                                            int wildcardsCount,
                                                            int playoffSize) {
        List<SeededQualifier> direct = new ArrayList<>();
        List<SeededQualifier> wildcardCandidates = new ArrayList<>();

        for (GroupStandingEntry entry : groupEntries) {
            Map<Long, TeamRegistration> regById = entry.orderedRegistrations().stream()
                    .collect(Collectors.toMap(TeamRegistration::getId, Function.identity()));
            List<StandingsResponse> standings = entry.standings();
            for (int idx = 0; idx < standings.size(); idx++) {
                StandingsResponse row = standings.get(idx);
                TeamRegistration reg = regById.get(row.teamRegistrationId());
                if (reg == null) {
                    continue;
                }
                SeededQualifier candidate = new SeededQualifier(reg, entry.group().getId(), idx + 1, row);
                if (idx < qualifiersPerGroup) {
                    direct.add(candidate);
                } else {
                    wildcardCandidates.add(candidate);
                }
            }
        }

        direct.sort(Comparator.comparingInt(SeededQualifier::groupRank)
                .thenComparing(SeededQualifier::standing, StandingsService.CROSS_GROUP_COMPARATOR));

        wildcardCandidates.sort(Comparator.comparingInt(SeededQualifier::groupRank)
                .thenComparing(SeededQualifier::standing, StandingsService.CROSS_GROUP_COMPARATOR));

        List<SeededQualifier> allQualifiers = new ArrayList<>(playoffSize);
        allQualifiers.addAll(direct);
        for (int i = 0; i < wildcardsCount && i < wildcardCandidates.size(); i++) {
            allQualifiers.add(wildcardCandidates.get(i));
        }

        if (allQualifiers.size() != playoffSize) {
            throw new InvalidStageConfigurationException(
                    "Unable to select " + playoffSize + " qualifiers from group standings");
        }

        int[] bracketSeedIndices = standardSeedOrder(playoffSize);
        int matchCount = playoffSize / 2;
        SeededQualifier[] homes = new SeededQualifier[matchCount];
        SeededQualifier[] aways = new SeededQualifier[matchCount];

        for (int i = 0; i < matchCount; i++) {
            homes[i] = allQualifiers.get(bracketSeedIndices[2 * i] - 1);
            aways[i] = allQualifiers.get(bracketSeedIndices[2 * i + 1] - 1);
        }

        avoidSameGroupFirstRoundClashes(homes, aways);

        List<BracketPairing> result = new ArrayList<>(matchCount);
        for (int i = 0; i < matchCount; i++) {
            result.add(new BracketPairing(homes[i].registration(), aways[i].registration()));
        }
        return List.copyOf(result);
    }

    private void avoidSameGroupFirstRoundClashes(SeededQualifier[] homes, SeededQualifier[] aways) {
        for (int i = 0; i < homes.length; i++) {
            if (!Objects.equals(homes[i].groupId(), aways[i].groupId())) {
                continue;
            }
            for (int j = 0; j < homes.length; j++) {
                if (i == j) {
                    continue;
                }
                boolean iResolved = !Objects.equals(homes[i].groupId(), aways[j].groupId());
                boolean jResolved = !Objects.equals(homes[j].groupId(), aways[i].groupId());
                if (iResolved && jResolved) {
                    SeededQualifier tmp = aways[i];
                    aways[i] = aways[j];
                    aways[j] = tmp;
                    break;
                }
            }
        }
    }

    private int[] standardSeedOrder(int size) {
        int[] order = new int[]{1, 2};
        while (order.length < size) {
            int nextSize = order.length * 2;
            int[] next = new int[nextSize];
            for (int i = 0; i < order.length; i++) {
                next[2 * i] = order[i];
                next[2 * i + 1] = nextSize + 1 - order[i];
            }
            order = next;
        }
        return order;
    }
}
