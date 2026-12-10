package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryRepository;
import br.gov.quixada.sports.category.CategoryStatus;
import br.gov.quixada.sports.category.exception.CategoryNotFoundException;
import br.gov.quixada.sports.category.exception.InactiveCategoryException;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.competition.exception.CompetitionNotEditableException;
import br.gov.quixada.sports.competition.exception.CompetitionNotFoundException;
import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.MatchRepository;
import br.gov.quixada.sports.match.MatchStatus;
import br.gov.quixada.sports.match.RoundRobinScheduler;
import br.gov.quixada.sports.match.StandingsService;
import br.gov.quixada.sports.match.dto.StandingsResponse;
import br.gov.quixada.sports.match.exception.InvalidMatchException;
import br.gov.quixada.sports.match.exception.MatchScheduleAlreadyExistsException;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.registration.TeamRegistrationRepository;
import br.gov.quixada.sports.registration.exception.InvalidRegistrationException;
import br.gov.quixada.sports.stage.dto.BracketMatchResponse;
import br.gov.quixada.sports.stage.dto.BracketResponse;
import br.gov.quixada.sports.stage.dto.BracketRoundResponse;
import br.gov.quixada.sports.stage.dto.BracketTeamSlotResponse;
import br.gov.quixada.sports.stage.dto.BracketUpdateRequest;
import br.gov.quixada.sports.stage.dto.CategoryFormatConfigureRequest;
import br.gov.quixada.sports.stage.dto.CategoryFormatResponse;
import br.gov.quixada.sports.stage.dto.GroupStandingsResponse;
import br.gov.quixada.sports.stage.dto.StageDetailResponse;
import br.gov.quixada.sports.stage.dto.StageGroupResponse;
import br.gov.quixada.sports.stage.dto.StageGroupTeamResponse;
import br.gov.quixada.sports.stage.dto.StageGroupsUpdateRequest;
import br.gov.quixada.sports.stage.dto.StageMatchGenerateRequest;
import br.gov.quixada.sports.stage.dto.StageResponse;
import br.gov.quixada.sports.stage.dto.StageStandingEntryResponse;
import br.gov.quixada.sports.stage.dto.StageStandingsResponse;
import br.gov.quixada.sports.stage.exception.InvalidStageConfigurationException;
import br.gov.quixada.sports.stage.exception.StageAlreadyConfiguredException;
import br.gov.quixada.sports.stage.exception.StageNotEditableException;
import br.gov.quixada.sports.stage.exception.StageNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StageService {

    private static final List<MatchStatus> STARTED_OR_FINISHED_MATCH_STATUSES =
            List.of(MatchStatus.IN_PROGRESS, MatchStatus.COMPLETED);
    private static final Set<Integer> ALLOWED_PLAYOFF_SIZES = Set.of(4, 8, 16);

    private final StageRepository stageRepository;
    private final StageGroupRepository stageGroupRepository;
    private final StageGroupTeamRepository stageGroupTeamRepository;
    private final CompetitionRepository competitionRepository;
    private final CategoryRepository categoryRepository;
    private final TeamRegistrationRepository teamRegistrationRepository;
    private final MatchRepository matchRepository;
    private final RoundRobinScheduler roundRobinScheduler;
    private final StandingsService standingsService;
    private final KnockoutBracketEngine bracketEngine;
    private final StageProgressionService stageProgressionService;
    private final StageBlueprintCodec blueprintCodec;
    private final Clock clock;

    @Transactional
    public CategoryFormatResponse configureFormat(Long competitionId,
                                                  Long categoryId,
                                                  CategoryFormatConfigureRequest request) {
        Competition competition = findCompetition(competitionId);
        Category category = categoryRepository.findByIdForUpdate(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException("Category not found"));

        validateCategoryBelongsToCompetition(category, competition);
        validateCategoryAndCompetitionEditable(competition, category);

        if (stageRepository.existsByCategoryIdAndStatusNot(categoryId, StageStatus.CANCELED)
                || matchRepository.existsActiveByCompetitionAndCategory(competitionId, categoryId, MatchStatus.CANCELED)) {
            throw new StageAlreadyConfiguredException(
                    "Format or active matches already exist for this competition and category");
        }

        List<TeamRegistration> approved = teamRegistrationRepository
                .findByCompetitionIdAndCategoryIdAndStatus(competitionId, categoryId, RegistrationStatus.APPROVED);

        boolean autoDraw = request.autoDraw() == null || request.autoDraw();
        boolean doubleRoundRobin = Boolean.TRUE.equals(request.doubleRoundRobin());
        boolean thirdPlaceMatch = Boolean.TRUE.equals(request.thirdPlaceMatch());

        List<Stage> createdStages = switch (request.preset()) {
            case GROUPS_AND_PLAYOFFS -> configureGroupsAndPlayoffs(
                    category, approved, request, doubleRoundRobin, thirdPlaceMatch, autoDraw);
            case KNOCKOUT_CUP -> configureKnockoutCup(category, approved, thirdPlaceMatch, autoDraw);
            case ROUND_ROBIN -> configureRoundRobin(category, approved, doubleRoundRobin);
        };

        List<StageResponse> responses = createdStages.stream().map(this::toStageResponse).toList();
        return new CategoryFormatResponse(competitionId, categoryId, request.preset(), responses);
    }

    @Transactional(readOnly = true)
    public List<StageResponse> listStages(Long competitionId, Long categoryId) {
        Competition competition = findCompetition(competitionId);
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException("Category not found"));
        validateCategoryBelongsToCompetition(category, competition);

        return stageRepository.findByCategoryIdAndStatusNotOrderByStageOrderAsc(categoryId, StageStatus.CANCELED)
                .stream()
                .map(this::toStageResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public StageDetailResponse getStageDetail(Long stageId) {
        Stage stage = findStage(stageId);
        Category category = stage.getCategory();
        List<StageGroupResponse> groups = stage.getType() == StageType.GROUP_STAGE
                ? loadStageGroupResponses(stageId)
                : List.of();

        return new StageDetailResponse(
                stage.getId(),
                category.getCompetition().getId(),
                category.getId(),
                stage.getStageOrder(),
                stage.getName(),
                stage.getType(),
                stage.getFormatPreset(),
                stage.getStatus(),
                blueprintCodec.deserialize(stage.getConfigJson()),
                groups
        );
    }

    @Transactional
    public List<StageGroupResponse> drawGroups(Long stageId) {
        Stage stage = findStageForUpdate(stageId);
        validateGroupStageEditable(stage);

        List<StageGroup> groups = stageGroupRepository.findByStageIdOrderByGroupOrderAsc(stageId);
        if (groups.isEmpty()) {
            throw new InvalidStageConfigurationException("No groups found for this stage");
        }

        Category category = stage.getCategory();
        List<TeamRegistration> approved = teamRegistrationRepository
                .findByCompetitionIdAndCategoryIdAndStatus(
                        category.getCompetition().getId(), category.getId(), RegistrationStatus.APPROVED);

        StageConfig config = blueprintCodec.deserialize(stage.getConfigJson());
        int qualifiersPerGroup = config.qualifiersPerGroup() != null ? config.qualifiersPerGroup() : 1;
        validateGroupTeamCount(approved.size(), groups.size(), qualifiersPerGroup);

        drawBalancedGroups(stage, groups, approved);
        return loadStageGroupResponses(stageId);
    }

    @Transactional
    public List<StageGroupResponse> updateGroups(Long stageId, StageGroupsUpdateRequest request) {
        Stage stage = findStageForUpdate(stageId);
        validateGroupStageEditable(stage);

        List<StageGroup> groups = stageGroupRepository.findByStageIdOrderByGroupOrderAsc(stageId);
        Map<Long, StageGroup> groupById = groups.stream()
                .collect(Collectors.toMap(StageGroup::getId, Function.identity()));

        if (request.groups().size() != groups.size()) {
            throw new InvalidStageConfigurationException("All stage groups must be included in the assignment");
        }

        Category category = stage.getCategory();
        List<TeamRegistration> approved = teamRegistrationRepository
                .findByCompetitionIdAndCategoryIdAndStatus(
                        category.getCompetition().getId(), category.getId(), RegistrationStatus.APPROVED);
        Map<Long, TeamRegistration> approvedById = approved.stream()
                .collect(Collectors.toMap(TeamRegistration::getId, Function.identity()));

        StageConfig config = blueprintCodec.deserialize(stage.getConfigJson());
        int minTeamsPerGroup = Math.max(2, config.qualifiersPerGroup() != null ? config.qualifiersPerGroup() : 1);

        Set<Long> seenGroupIds = new HashSet<>();
        Set<Long> seenRegIds = new HashSet<>();
        List<StageGroupTeam> newAssignments = new ArrayList<>(approved.size());

        for (StageGroupsUpdateRequest.GroupAssignment assignment : request.groups()) {
            StageGroup group = groupById.get(assignment.groupId());
            if (group == null) {
                throw new InvalidStageConfigurationException("Group id " + assignment.groupId() + " does not belong to this stage");
            }
            if (!seenGroupIds.add(group.getId())) {
                throw new InvalidStageConfigurationException("Duplicate group id in assignment: " + group.getId());
            }
            if (assignment.teamRegistrationIds().size() < minTeamsPerGroup) {
                throw new InvalidStageConfigurationException(
                        "Each group must have at least " + minTeamsPerGroup + " teams");
            }
            int seed = 1;
            for (Long regId : assignment.teamRegistrationIds()) {
                TeamRegistration reg = approvedById.get(regId);
                if (reg == null) {
                    throw new InvalidStageConfigurationException(
                            "Team registration " + regId + " is not an approved registration in this category");
                }
                if (!seenRegIds.add(regId)) {
                    throw new InvalidStageConfigurationException(
                            "Team registration " + regId + " cannot be assigned to multiple groups");
                }
                newAssignments.add(StageGroupTeam.builder()
                        .stage(stage)
                        .group(group)
                        .teamRegistration(reg)
                        .seed(seed++)
                        .build());
            }
        }

        if (seenRegIds.size() != approvedById.size()) {
            throw new InvalidStageConfigurationException(
                    "All approved team registrations in this category must be assigned to a group");
        }

        stageGroupTeamRepository.deleteByStageId(stageId);
        stageGroupTeamRepository.flush();
        stageGroupTeamRepository.saveAll(newAssignments);

        return loadStageGroupResponses(stageId);
    }

    @Transactional
    public List<Match> generateStageMatches(Long stageId, StageMatchGenerateRequest request) {
        Stage stage = findStageForUpdate(stageId);
        Category category = stage.getCategory();
        Competition competition = category.getCompetition();

        validateCategoryAndCompetitionEditable(competition, category);
        if (stage.getStatus() == StageStatus.CANCELED || stage.getStatus() == StageStatus.COMPLETED) {
            throw new StageNotEditableException("Canceled or completed stage cannot generate matches");
        }

        StageMatchGenerateRequest effectiveRequest = request != null
                ? request
                : new StageMatchGenerateRequest(null, null, null);
        LocalDateTime firstRoundAt = effectiveRequest.firstRoundAt();
        int daysStep = effectiveRequest.daysBetweenRounds() != null ? effectiveRequest.daysBetweenRounds() : 7;
        String venue = normalizeVenue(effectiveRequest.defaultVenue());

        return switch (stage.getType()) {
            case GROUP_STAGE -> generateGroupStageMatches(stage, competition, firstRoundAt, daysStep, venue);
            case ROUND_ROBIN -> generateRoundRobinStageMatches(stage, competition, category, firstRoundAt, daysStep, venue);
            case KNOCKOUT -> scheduleKnockoutStageMatches(stage, competition, category, firstRoundAt, daysStep, venue);
        };
    }

    @Transactional(readOnly = true)
    public StageStandingsResponse getStageStandings(Long stageId) {
        Stage stage = findStage(stageId);
        if (stage.getType() == StageType.KNOCKOUT) {
            throw new InvalidStageConfigurationException("Knockout stages use the bracket endpoint instead of standings");
        }

        if (stage.getType() == StageType.ROUND_ROBIN) {
            Category category = stage.getCategory();
            List<TeamRegistration> approved = teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                    category.getCompetition().getId(), category.getId(), RegistrationStatus.APPROVED);
            List<Match> completed = matchRepository.findByStageIdAndStatus(stageId, MatchStatus.COMPLETED);
            List<StandingsResponse> standings = standingsService.calculateFromParticipantsAndMatches(approved, completed);
            return new StageStandingsResponse(stageId, StageType.ROUND_ROBIN, List.of(), standings);
        }

        StageConfig config = blueprintCodec.deserialize(stage.getConfigJson());
        int qualifiersPerGroup = config.qualifiersPerGroup() != null ? config.qualifiersPerGroup() : 2;
        int wildcardsCount = config.wildcardsCount() != null ? config.wildcardsCount() : 0;

        List<KnockoutBracketEngine.GroupStandingEntry> entries = stageProgressionService.computeGroupStandingEntries(stage);

        Set<Long> wildcardWinnerIds = new HashSet<>();
        if (wildcardsCount > 0) {
            List<StandingsResponse> candidates = new ArrayList<>();
            for (KnockoutBracketEngine.GroupStandingEntry entry : entries) {
                for (int i = qualifiersPerGroup; i < entry.standings().size(); i++) {
                    candidates.add(entry.standings().get(i));
                }
            }
            candidates.sort(StandingsService.CROSS_GROUP_COMPARATOR);
            for (int i = 0; i < wildcardsCount && i < candidates.size(); i++) {
                wildcardWinnerIds.add(candidates.get(i).teamRegistrationId());
            }
        }

        List<GroupStandingsResponse> groupStandings = new ArrayList<>(entries.size());
        for (KnockoutBracketEngine.GroupStandingEntry entry : entries) {
            List<StandingsResponse> rows = entry.standings();
            List<StageStandingEntryResponse> decorated = new ArrayList<>(rows.size());
            for (int idx = 0; idx < rows.size(); idx++) {
                StandingsResponse row = rows.get(idx);
                if (idx < qualifiersPerGroup) {
                    decorated.add(new StageStandingEntryResponse(row, true, "DIRECT"));
                } else if (wildcardWinnerIds.contains(row.teamRegistrationId())) {
                    decorated.add(new StageStandingEntryResponse(row, true, "WILDCARD"));
                } else {
                    decorated.add(new StageStandingEntryResponse(row, false, null));
                }
            }
            groupStandings.add(new GroupStandingsResponse(
                    entry.group().getId(),
                    entry.group().getCode(),
                    entry.group().getName(),
                    List.copyOf(decorated)
            ));
        }

        return new StageStandingsResponse(stageId, StageType.GROUP_STAGE, List.copyOf(groupStandings), List.of());
    }

    @Transactional(readOnly = true)
    public BracketResponse getBracket(Long stageId) {
        Stage stage = findStage(stageId);
        if (stage.getType() != StageType.KNOCKOUT) {
            throw new InvalidStageConfigurationException("Only knockout stages have a bracket");
        }
        return buildBracketResponse(stage);
    }

    @Transactional
    public BracketResponse updateBracket(Long stageId, BracketUpdateRequest request) {
        Stage stage = findStageForUpdate(stageId);
        if (stage.getType() != StageType.KNOCKOUT) {
            throw new InvalidStageConfigurationException("Only knockout stages have a bracket");
        }
        if (stage.getStatus() == StageStatus.CANCELED || stage.getStatus() == StageStatus.COMPLETED) {
            throw new StageNotEditableException("Canceled or completed knockout stage cannot be edited");
        }
        if (matchRepository.existsByStageIdAndStatusIn(stageId, STARTED_OR_FINISHED_MATCH_STATUSES)) {
            throw new StageNotEditableException(
                    "Bracket cannot be edited after a knockout match has started or completed");
        }

        List<Match> round1Matches = matchRepository.findByStageIdAndRoundOrderByBracketPositionAscIdAsc(stageId, 1);
        if (round1Matches.isEmpty()) {
            throw new InvalidStageConfigurationException("No Round 1 matches exist in this knockout stage");
        }
        if (request.matches().size() != round1Matches.size()) {
            throw new InvalidStageConfigurationException(
                    "All " + round1Matches.size() + " Round 1 matches must be provided");
        }

        Map<Long, Match> round1ById = round1Matches.stream()
                .collect(Collectors.toMap(Match::getId, Function.identity()));

        Map<Long, TeamRegistration> expectedTeams = resolveExpectedRound1Teams(stage, round1Matches);

        Set<Long> seenMatchIds = new HashSet<>();
        Set<Long> seenRegIds = new HashSet<>();
        for (BracketUpdateRequest.BracketMatchPairing pairing : request.matches()) {
            Match match = round1ById.get(pairing.matchId());
            if (match == null) {
                throw new InvalidStageConfigurationException(
                        "Match " + pairing.matchId() + " is not a Round 1 match of this stage");
            }
            if (!seenMatchIds.add(match.getId())) {
                throw new InvalidStageConfigurationException("Duplicate match id in bracket update: " + match.getId());
            }
            if (Objects.equals(pairing.homeRegistrationId(), pairing.awayRegistrationId())) {
                throw new InvalidStageConfigurationException("Home and away teams must be different");
            }
            if (!expectedTeams.containsKey(pairing.homeRegistrationId())
                    || !expectedTeams.containsKey(pairing.awayRegistrationId())) {
                throw new InvalidStageConfigurationException(
                        "All bracket teams must belong to the qualified or approved stage pool");
            }
            if (!seenRegIds.add(pairing.homeRegistrationId())
                    || !seenRegIds.add(pairing.awayRegistrationId())) {
                throw new InvalidStageConfigurationException(
                        "Duplicate team registration in Round 1 bracket: each team can appear only once");
            }
        }

        if (seenRegIds.size() != expectedTeams.size()) {
            throw new InvalidStageConfigurationException("Every team in the stage must be placed in the bracket");
        }

        for (BracketUpdateRequest.BracketMatchPairing pairing : request.matches()) {
            Match match = round1ById.get(pairing.matchId());
            match.setRegistrations(
                    expectedTeams.get(pairing.homeRegistrationId()),
                    expectedTeams.get(pairing.awayRegistrationId()));
        }

        return buildBracketResponse(stage);
    }

    private List<Stage> configureGroupsAndPlayoffs(Category category,
                                                     List<TeamRegistration> approved,
                                                     CategoryFormatConfigureRequest request,
                                                     boolean doubleRoundRobin,
                                                     boolean thirdPlaceMatch,
                                                     boolean autoDraw) {
        if (request.groupCount() == null || request.qualifiersPerGroup() == null) {
            throw new InvalidStageConfigurationException(
                    "groupCount and qualifiersPerGroup are required for GROUPS_AND_PLAYOFFS");
        }

        int groupCount = request.groupCount();
        int qualifiersPerGroup = request.qualifiersPerGroup();
        int directTotal = groupCount * qualifiersPerGroup;

        int playoffSize = request.playoffSize() != null
                ? request.playoffSize()
                : resolveDefaultPlayoffSize(directTotal);

        if (!ALLOWED_PLAYOFF_SIZES.contains(playoffSize)) {
            throw new InvalidStageConfigurationException("playoffSize must be 4, 8, or 16");
        }
        if (directTotal > playoffSize) {
            throw new InvalidStageConfigurationException(
                    "groupCount * qualifiersPerGroup (" + directTotal + ") cannot exceed playoffSize (" + playoffSize + ")");
        }

        int wildcardsCount = playoffSize - directTotal;
        if (approved.size() < playoffSize) {
            throw new InvalidStageConfigurationException(
                    "At least " + playoffSize + " approved teams are required for this playoff size");
        }
        validateGroupTeamCount(approved.size(), groupCount, qualifiersPerGroup);

        String seedingRule = (wildcardsCount == 0 && groupCount % 2 == 0 && qualifiersPerGroup == 2)
                ? "CROSS_GROUP_CLASSIC"
                : "OVERALL_RANKING";

        StageConfig groupConfig = StageConfig.groupStage(
                doubleRoundRobin, groupCount, qualifiersPerGroup, wildcardsCount, playoffSize, seedingRule);
        Stage groupStage = stageRepository.save(Stage.builder()
                .category(category)
                .stageOrder(1)
                .name("Group Stage")
                .type(StageType.GROUP_STAGE)
                .formatPreset(FormatPreset.GROUPS_AND_PLAYOFFS)
                .status(StageStatus.DRAFT)
                .configJson(blueprintCodec.serialize(groupConfig))
                .build());

        List<StageGroup> groups = createGroups(groupStage, groupCount);
        if (autoDraw) {
            drawBalancedGroups(groupStage, groups, approved);
        }

        StageConfig knockoutConfig = StageConfig.knockout(playoffSize, thirdPlaceMatch);
        Stage knockoutStage = stageRepository.save(Stage.builder()
                .category(category)
                .stageOrder(2)
                .name("Playoffs")
                .type(StageType.KNOCKOUT)
                .formatPreset(FormatPreset.GROUPS_AND_PLAYOFFS)
                .status(StageStatus.DRAFT)
                .configJson(blueprintCodec.serialize(knockoutConfig))
                .build());

        persistBracketSkeleton(knockoutStage, playoffSize, thirdPlaceMatch);

        return List.of(groupStage, knockoutStage);
    }

    private List<Stage> configureKnockoutCup(Category category,
                                             List<TeamRegistration> approved,
                                             boolean thirdPlaceMatch,
                                             boolean autoDraw) {
        int teamCount = approved.size();
        if (teamCount < 4 || !KnockoutBracketEngine.isExactPowerOfTwo(teamCount)) {
            throw new InvalidStageConfigurationException(
                    "Knockout cup requires an exact power-of-2 number of approved teams (4, 8, 16, 32...)");
        }

        StageConfig config = StageConfig.knockout(teamCount, thirdPlaceMatch);
        Stage knockoutStage = stageRepository.save(Stage.builder()
                .category(category)
                .stageOrder(1)
                .name("Knockout Cup")
                .type(StageType.KNOCKOUT)
                .formatPreset(FormatPreset.KNOCKOUT_CUP)
                .status(StageStatus.DRAFT)
                .configJson(blueprintCodec.serialize(config))
                .build());

        List<Match> round1Matches = persistBracketSkeleton(knockoutStage, teamCount, thirdPlaceMatch);
        if (autoDraw) {
            assignTeamsRandomlyToRound1(round1Matches, approved);
        }

        return List.of(knockoutStage);
    }

    private List<Stage> configureRoundRobin(Category category,
                                            List<TeamRegistration> approved,
                                            boolean doubleRoundRobin) {
        if (approved.size() < 2) {
            throw new InvalidStageConfigurationException("At least 2 approved teams are required for ROUND_ROBIN");
        }

        Stage stage = stageRepository.save(Stage.builder()
                .category(category)
                .stageOrder(1)
                .name("Round-Robin League")
                .type(StageType.ROUND_ROBIN)
                .formatPreset(FormatPreset.ROUND_ROBIN)
                .status(StageStatus.DRAFT)
                .configJson(blueprintCodec.serialize(StageConfig.roundRobin(doubleRoundRobin)))
                .build());

        return List.of(stage);
    }

    private List<Match> persistBracketSkeleton(Stage knockoutStage, int playoffSize, boolean thirdPlaceMatch) {
        List<List<Match>> roundsDescending = bracketEngine.buildBracketSkeleton(
                knockoutStage, playoffSize, thirdPlaceMatch);
        List<Match> round1Matches = List.of();
        for (List<Match> roundMatches : roundsDescending) {
            List<Match> saved = matchRepository.saveAll(roundMatches);
            matchRepository.flush();
            if (!saved.isEmpty() && saved.getFirst().getRound() == 1) {
                round1Matches = saved;
            }
        }
        return round1Matches;
    }

    private List<StageGroup> createGroups(Stage groupStage, int groupCount) {
        List<StageGroup> groups = new ArrayList<>(groupCount);
        for (int i = 0; i < groupCount; i++) {
            String code = groupCode(i);
            groups.add(StageGroup.builder()
                    .stage(groupStage)
                    .code(code)
                    .name("Group " + code)
                    .groupOrder(i + 1)
                    .build());
        }
        return stageGroupRepository.saveAll(groups);
    }

    private String groupCode(int index) {
        return String.valueOf((char) ('A' + index));
    }

    private void drawBalancedGroups(Stage stage, List<StageGroup> groups, List<TeamRegistration> approved) {
        List<TeamRegistration> shuffled = new ArrayList<>(approved);
        Collections.shuffle(shuffled);

        stageGroupTeamRepository.deleteByStageId(stage.getId());
        stageGroupTeamRepository.flush();

        List<StageGroupTeam> assignments = new ArrayList<>(shuffled.size());
        int[] seedCounters = new int[groups.size()];
        for (int i = 0; i < shuffled.size(); i++) {
            int groupIdx = i % groups.size();
            assignments.add(StageGroupTeam.builder()
                    .stage(stage)
                    .group(groups.get(groupIdx))
                    .teamRegistration(shuffled.get(i))
                    .seed(++seedCounters[groupIdx])
                    .build());
        }
        stageGroupTeamRepository.saveAll(assignments);
    }

    private void assignTeamsRandomlyToRound1(List<Match> round1Matches, List<TeamRegistration> teams) {
        List<TeamRegistration> shuffled = new ArrayList<>(teams);
        Collections.shuffle(shuffled);
        for (int i = 0; i < round1Matches.size(); i++) {
            round1Matches.get(i).setRegistrations(shuffled.get(2 * i), shuffled.get(2 * i + 1));
        }
    }

    private List<Match> generateGroupStageMatches(Stage stage,
                                                  Competition competition,
                                                  LocalDateTime firstRoundAt,
                                                  int daysStep,
                                                  String venue) {
        if (stage.getStatus() != StageStatus.DRAFT
                || matchRepository.existsByStageIdAndStatusNot(stage.getId(), MatchStatus.CANCELED)) {
            throw new MatchScheduleAlreadyExistsException("Matches have already been generated for this stage");
        }

        List<StageGroup> groups = stageGroupRepository.findByStageIdOrderByGroupOrderAsc(stage.getId());
        List<StageGroupTeam> groupTeams = stageGroupTeamRepository
                .findByStageIdOrderByGroupGroupOrderAscIdAsc(stage.getId());

        Map<Long, List<TeamRegistration>> teamsByGroup = new LinkedHashMap<>();
        for (StageGroup group : groups) {
            teamsByGroup.put(group.getId(), new ArrayList<>());
        }
        for (StageGroupTeam sgt : groupTeams) {
            teamsByGroup.computeIfAbsent(sgt.getGroup().getId(), k -> new ArrayList<>())
                    .add(sgt.getTeamRegistration());
        }

        for (StageGroup group : groups) {
            if (teamsByGroup.getOrDefault(group.getId(), List.of()).size() < 2) {
                throw new InvalidStageConfigurationException(
                        "All groups must have at least 2 assigned teams before generating matches");
            }
        }

        StageConfig config = blueprintCodec.deserialize(stage.getConfigJson());
        boolean doubleRoundRobin = config.isDoubleRoundRobin();

        List<Match> matches = new ArrayList<>();
        for (StageGroup group : groups) {
            List<RoundRobinScheduler.ScheduledPairing> pairings = roundRobinScheduler.generate(
                    teamsByGroup.get(group.getId()), doubleRoundRobin);
            for (RoundRobinScheduler.ScheduledPairing pairing : pairings) {
                LocalDateTime matchTime = computeMatchTime(competition, firstRoundAt, daysStep, pairing.round());
                matches.add(Match.builder()
                        .stage(stage)
                        .group(group)
                        .round(pairing.round())
                        .scheduledAt(matchTime)
                        .venue(venue)
                        .status(MatchStatus.SCHEDULED)
                        .homeRegistration(pairing.home())
                        .awayRegistration(pairing.away())
                        .build());
            }
        }

        List<Match> saved = matchRepository.saveAll(matches);
        stage.start();
        return saved;
    }

    private List<Match> generateRoundRobinStageMatches(Stage stage,
                                                       Competition competition,
                                                       Category category,
                                                       LocalDateTime firstRoundAt,
                                                       int daysStep,
                                                       String venue) {
        if (stage.getStatus() != StageStatus.DRAFT
                || matchRepository.existsByStageIdAndStatusNot(stage.getId(), MatchStatus.CANCELED)) {
            throw new MatchScheduleAlreadyExistsException("Matches have already been generated for this stage");
        }

        List<TeamRegistration> approved = teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                competition.getId(), category.getId(), RegistrationStatus.APPROVED);
        StageConfig config = blueprintCodec.deserialize(stage.getConfigJson());

        List<RoundRobinScheduler.ScheduledPairing> pairings = roundRobinScheduler.generate(
                approved, config.isDoubleRoundRobin());

        List<Match> matches = new ArrayList<>(pairings.size());
        for (RoundRobinScheduler.ScheduledPairing pairing : pairings) {
            LocalDateTime matchTime = computeMatchTime(competition, firstRoundAt, daysStep, pairing.round());
            matches.add(Match.builder()
                    .stage(stage)
                    .round(pairing.round())
                    .scheduledAt(matchTime)
                    .venue(venue)
                    .status(MatchStatus.SCHEDULED)
                    .homeRegistration(pairing.home())
                    .awayRegistration(pairing.away())
                    .build());
        }

        List<Match> saved = matchRepository.saveAll(matches);
        stage.start();
        return saved;
    }

    private List<Match> scheduleKnockoutStageMatches(Stage stage,
                                                     Competition competition,
                                                     Category category,
                                                     LocalDateTime firstRoundAt,
                                                     int daysStep,
                                                     String venue) {
        List<Match> allMatches = matchRepository.findByStageIdOrderByRoundAscBracketPositionAscIdAsc(stage.getId());
        if (allMatches.isEmpty()) {
            throw new InvalidStageConfigurationException("No bracket matches found for this knockout stage");
        }

        List<Match> round1Matches = allMatches.stream().filter(m -> m.getRound() == 1).toList();
        boolean round1HasEmptySlots = round1Matches.stream()
                .anyMatch(m -> m.getHomeRegistration() == null || m.getAwayRegistration() == null);

        if (round1HasEmptySlots && stage.getFormatPreset() == FormatPreset.KNOCKOUT_CUP) {
            List<TeamRegistration> approved = teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                    competition.getId(), category.getId(), RegistrationStatus.APPROVED);
            if (approved.size() != round1Matches.size() * 2) {
                throw new InvalidStageConfigurationException(
                        "Approved team count does not match Round 1 knockout bracket slots");
            }
            assignTeamsRandomlyToRound1(round1Matches, approved);
        }

        for (Match m : allMatches) {
            if (m.getStatus() == MatchStatus.SCHEDULED) {
                LocalDateTime newTime = firstRoundAt != null
                        ? computeMatchTime(competition, firstRoundAt, daysStep, m.getRound())
                        : m.getScheduledAt();
                String newVenue = venue != null ? venue : m.getVenue();
                m.updateScheduleDetails(newTime, newVenue);
            }
        }

        stage.start();
        return allMatches;
    }

    private LocalDateTime computeMatchTime(Competition competition,
                                           LocalDateTime firstRoundAt,
                                           int daysStep,
                                           int round) {
        if (firstRoundAt == null) {
            return null;
        }
        LocalDateTime matchTime;
        try {
            long offsetDays = Math.multiplyExact((long) (round - 1), (long) daysStep);
            matchTime = firstRoundAt.plusDays(offsetDays);
        } catch (DateTimeException | ArithmeticException ex) {
            throw new InvalidMatchException("Generated schedule exceeds the competition period");
        }
        LocalDate matchDate = matchTime.toLocalDate();
        if (matchDate.isBefore(competition.getStartDate()) || matchDate.isAfter(competition.getEndDate())) {
            throw new InvalidMatchException("Generated schedule exceeds the competition period");
        }
        return matchTime;
    }

    private Map<Long, TeamRegistration> resolveExpectedRound1Teams(Stage stage, List<Match> round1Matches) {
        Map<Long, TeamRegistration> fromBracket = new LinkedHashMap<>();
        for (Match m : round1Matches) {
            if (m.getHomeRegistration() != null) {
                fromBracket.put(m.getHomeRegistration().getId(), m.getHomeRegistration());
            }
            if (m.getAwayRegistration() != null) {
                fromBracket.put(m.getAwayRegistration().getId(), m.getAwayRegistration());
            }
        }
        if (fromBracket.size() == round1Matches.size() * 2) {
            return fromBracket;
        }
        if (stage.getFormatPreset() == FormatPreset.KNOCKOUT_CUP) {
            Category category = stage.getCategory();
            return teamRegistrationRepository.findByCompetitionIdAndCategoryIdAndStatus(
                            category.getCompetition().getId(), category.getId(), RegistrationStatus.APPROVED)
                    .stream()
                    .collect(Collectors.toMap(TeamRegistration::getId, Function.identity()));
        }
        throw new InvalidStageConfigurationException(
                "Round 1 playoff teams are not yet populated; complete the group stage first");
    }

    private BracketResponse buildBracketResponse(Stage stage) {
        List<Match> matches = matchRepository.findByStageIdOrderByRoundAscBracketPositionAscIdAsc(stage.getId());
        StageConfig config = blueprintCodec.deserialize(stage.getConfigJson());
        int totalRounds = matches.stream().mapToInt(Match::getRound).max().orElse(0);

        Map<Integer, List<Match>> byRound = new LinkedHashMap<>();
        for (Match m : matches) {
            byRound.computeIfAbsent(m.getRound(), k -> new ArrayList<>()).add(m);
        }

        List<BracketRoundResponse> roundResponses = new ArrayList<>(byRound.size());
        for (Map.Entry<Integer, List<Match>> entry : byRound.entrySet()) {
            int round = entry.getKey();
            List<Match> roundMatches = entry.getValue();
            boolean onlyThirdPlace = roundMatches.size() == 1 && roundMatches.getFirst().isThirdPlace();
            String label = bracketEngine.roundLabel(round, totalRounds, onlyThirdPlace);

            List<BracketMatchResponse> matchResponses = roundMatches.stream()
                    .map(this::toBracketMatchResponse)
                    .toList();
            roundResponses.add(new BracketRoundResponse(round, label, matchResponses));
        }

        Match finalMatch = matches.stream()
                .filter(m -> m.getRound() == totalRounds && !m.isThirdPlace())
                .findFirst()
                .orElse(null);
        Match thirdPlaceMatch = matches.stream()
                .filter(Match::isThirdPlace)
                .findFirst()
                .orElse(null);

        BracketTeamSlotResponse champion = null;
        BracketTeamSlotResponse runnerUp = null;
        if (finalMatch != null && finalMatch.getStatus() == MatchStatus.COMPLETED
                && finalMatch.getWinnerRegistration() != null) {
            TeamRegistration winner = finalMatch.getWinnerRegistration();
            champion = toTeamSlot(winner);
            TeamRegistration loser = resolveLoser(finalMatch, winner);
            runnerUp = toTeamSlot(loser);
        }

        BracketTeamSlotResponse thirdPlace = null;
        if (thirdPlaceMatch != null && thirdPlaceMatch.getStatus() == MatchStatus.COMPLETED
                && thirdPlaceMatch.getWinnerRegistration() != null) {
            thirdPlace = toTeamSlot(thirdPlaceMatch.getWinnerRegistration());
        }

        return new BracketResponse(
                stage.getId(),
                stage.getStatus(),
                config.isThirdPlaceMatch(),
                champion,
                runnerUp,
                thirdPlace,
                List.copyOf(roundResponses)
        );
    }

    private BracketMatchResponse toBracketMatchResponse(Match match) {
        return new BracketMatchResponse(
                match.getId(),
                match.getRound(),
                match.getBracketPosition(),
                match.isThirdPlace(),
                match.getStatus(),
                match.getScheduledAt(),
                match.getVenue(),
                toTeamSlot(match.getHomeRegistration()),
                toTeamSlot(match.getAwayRegistration()),
                match.getHomeGoals(),
                match.getAwayGoals(),
                match.getHomePenaltyGoals(),
                match.getAwayPenaltyGoals(),
                match.getWinnerRegistration() != null ? match.getWinnerRegistration().getId() : null,
                match.getResolutionType(),
                match.getNextMatch() != null ? match.getNextMatch().getId() : null,
                match.getNextMatchSlot(),
                match.getNotes()
        );
    }

    private BracketTeamSlotResponse toTeamSlot(TeamRegistration reg) {
        if (reg == null) {
            return null;
        }
        return new BracketTeamSlotResponse(
                reg.getId(),
                reg.getTeam() != null ? reg.getTeam().getId() : null,
                reg.getTeam() != null ? reg.getTeam().getName() : null
        );
    }

    private TeamRegistration resolveLoser(Match match, TeamRegistration winner) {
        if (winner == null || match.getHomeRegistration() == null || match.getAwayRegistration() == null) {
            return null;
        }
        if (Objects.equals(match.getHomeRegistration().getId(), winner.getId())) {
            return match.getAwayRegistration();
        }
        return match.getHomeRegistration();
    }

    private List<StageGroupResponse> loadStageGroupResponses(Long stageId) {
        List<StageGroup> groups = stageGroupRepository.findByStageIdOrderByGroupOrderAsc(stageId);
        List<StageGroupTeam> assignments = stageGroupTeamRepository
                .findByStageIdOrderByGroupGroupOrderAscIdAsc(stageId);

        Map<Long, List<StageGroupTeamResponse>> teamsByGroup = new HashMap<>();
        for (StageGroupTeam sgt : assignments) {
            TeamRegistration reg = sgt.getTeamRegistration();
            teamsByGroup.computeIfAbsent(sgt.getGroup().getId(), k -> new ArrayList<>())
                    .add(new StageGroupTeamResponse(
                            reg.getId(),
                            reg.getTeam() != null ? reg.getTeam().getId() : null,
                            reg.getTeam() != null ? reg.getTeam().getName() : null,
                            sgt.getSeed()
                    ));
        }

        return groups.stream()
                .map(group -> new StageGroupResponse(
                        group.getId(),
                        group.getCode(),
                        group.getName(),
                        group.getGroupOrder(),
                        List.copyOf(teamsByGroup.getOrDefault(group.getId(), List.of()))
                ))
                .toList();
    }

    private StageResponse toStageResponse(Stage stage) {
        return new StageResponse(
                stage.getId(),
                stage.getStageOrder(),
                stage.getName(),
                stage.getType(),
                stage.getFormatPreset(),
                stage.getStatus(),
                blueprintCodec.deserialize(stage.getConfigJson()),
                stage.getCanceledAt()
        );
    }

    private int resolveDefaultPlayoffSize(int directTotal) {
        for (int candidate : List.of(4, 8, 16)) {
            if (candidate >= directTotal) {
                return candidate;
            }
        }
        throw new InvalidStageConfigurationException(
                "groupCount * qualifiersPerGroup (" + directTotal + ") cannot exceed 16");
    }

    private void validateGroupTeamCount(int totalTeams, int groupCount, int qualifiersPerGroup) {
        int minPerGroup = Math.max(2, qualifiersPerGroup);
        if (totalTeams < groupCount * minPerGroup) {
            throw new InvalidStageConfigurationException(
                    "At least " + (groupCount * minPerGroup) + " approved teams are required for "
                            + groupCount + " groups with " + qualifiersPerGroup + " qualifier(s) each");
        }
    }

    private void validateGroupStageEditable(Stage stage) {
        if (stage.getType() != StageType.GROUP_STAGE) {
            throw new InvalidStageConfigurationException("Operation is only supported for GROUP_STAGE stages");
        }
        if (stage.getStatus() != StageStatus.DRAFT
                || matchRepository.existsByStageIdAndStatusNot(stage.getId(), MatchStatus.CANCELED)) {
            throw new StageNotEditableException("Groups can only be modified before matches are generated");
        }
    }

    private void validateCategoryBelongsToCompetition(Category category, Competition competition) {
        if (!category.getCompetition().getId().equals(competition.getId())) {
            throw new InvalidRegistrationException("Category does not belong to the informed competition");
        }
    }

    private void validateCategoryAndCompetitionEditable(Competition competition, Category category) {
        CompetitionStatus competitionStatus = competition.calculateStatus(LocalDate.now(clock));
        if (competitionStatus == CompetitionStatus.CANCELED || competitionStatus == CompetitionStatus.COMPLETED) {
            throw new CompetitionNotEditableException(
                    "A canceled or completed competition does not allow stage configuration or match generation");
        }
        if (category.getStatus() != null && category.getStatus() != CategoryStatus.ACTIVE) {
            throw new InactiveCategoryException("Category is inactive and cannot configure stages or generate matches");
        }
    }

    private String normalizeVenue(String venue) {
        return (venue == null || venue.isBlank()) ? null : venue.trim();
    }

    private Competition findCompetition(Long id) {
        return competitionRepository.findById(id)
                .orElseThrow(() -> new CompetitionNotFoundException("Competition not found"));
    }

    private Stage findStage(Long id) {
        return stageRepository.findById(id)
                .orElseThrow(() -> new StageNotFoundException("Stage not found"));
    }

    private Stage findStageForUpdate(Long id) {
        return stageRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new StageNotFoundException("Stage not found"));
    }
}
