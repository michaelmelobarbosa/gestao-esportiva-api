package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.athlete.Athlete;
import br.gov.quixada.sports.athlete.AthleteRepository;
import br.gov.quixada.sports.athlete.AthleteStatus;
import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryRepository;
import br.gov.quixada.sports.category.CategoryStatus;
import br.gov.quixada.sports.club.Club;
import br.gov.quixada.sports.club.ClubRepository;
import br.gov.quixada.sports.club.ClubStatus;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.MatchRepository;
import br.gov.quixada.sports.match.MatchResolutionType;
import br.gov.quixada.sports.match.MatchService;
import br.gov.quixada.sports.match.MatchStatus;
import br.gov.quixada.sports.match.dto.MatchAdministrativeDecisionRequest;
import br.gov.quixada.sports.match.dto.MatchResultRequest;
import br.gov.quixada.sports.modality.Modality;
import br.gov.quixada.sports.modality.ModalityRepository;
import br.gov.quixada.sports.modality.ModalityStatus;
import br.gov.quixada.sports.registration.AthleteRegistration;
import br.gov.quixada.sports.registration.AthleteRegistrationRepository;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.registration.TeamRegistrationRepository;
import br.gov.quixada.sports.registration.TeamRegistrationService;
import br.gov.quixada.sports.shared.Address;
import br.gov.quixada.sports.shared.Gender;
import br.gov.quixada.sports.stage.dto.CategoryFormatConfigureRequest;
import br.gov.quixada.sports.stage.dto.StageMatchGenerateRequest;
import br.gov.quixada.sports.team.Team;
import br.gov.quixada.sports.team.TeamRepository;
import br.gov.quixada.sports.team.TeamStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
@DisplayName("Stage formats end-to-end JPA lifecycle")
class StageEndToEndJpaTest {

    @Autowired
    private ModalityRepository modalityRepository;
    @Autowired
    private CompetitionRepository competitionRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ClubRepository clubRepository;
    @Autowired
    private TeamRepository teamRepository;
    @Autowired
    private AthleteRepository athleteRepository;
    @Autowired
    private TeamRegistrationRepository teamRegistrationRepository;
    @Autowired
    private AthleteRegistrationRepository athleteRegistrationRepository;
    @Autowired
    private StageService stageService;
    @Autowired
    private MatchService matchService;
    @Autowired
    private MatchRepository matchRepository;
    @Autowired
    private TeamRegistrationService teamRegistrationService;

    private record SeededCategory(Competition competition, Category category, List<TeamRegistration> registrations) {
    }

    private SeededCategory seedApprovedTeams(String suffix, int count) {
        Modality modality = modalityRepository.save(Modality.builder()
                .name("Futsal " + suffix)
                .status(ModalityStatus.ACTIVE)
                .build());

        LocalDate today = LocalDate.now();
        Competition competition = competitionRepository.save(Competition.builder()
                .name("Copa " + suffix)
                .year(today.getYear())
                .modality(modality)
                .registrationStartDate(today.minusDays(10))
                .registrationEndDate(today.minusDays(2))
                .startDate(today.minusDays(1))
                .endDate(today.plusDays(60))
                .status(CompetitionStatus.IN_PROGRESS)
                .build());

        Category category = categoryRepository.save(Category.builder()
                .name("Principal " + suffix)
                .minAge(18)
                .maxAge(40)
                .minAthletes(1)
                .maxAthletes(20)
                .competition(competition)
                .status(CategoryStatus.ACTIVE)
                .build());

        Club club = clubRepository.save(Club.builder()
                .name("Club " + suffix)
                .manager("Director")
                .phone("88999999999")
                .address(new Address("Street", "1", "Center", "Quixada", "63900-000"))
                .status(ClubStatus.ACTIVE)
                .build());

        List<TeamRegistration> regs = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            Team team = teamRepository.save(Team.builder()
                    .name("Team " + suffix + " " + i)
                    .club(club)
                    .modality(modality)
                    .manager("Coach " + i)
                    .status(TeamStatus.ACTIVE)
                    .build());

            TeamRegistration reg = teamRegistrationRepository.save(TeamRegistration.builder()
                    .competition(competition)
                    .category(category)
                    .team(team)
                    .status(RegistrationStatus.APPROVED)
                    .build());

            Athlete athlete = athleteRepository.save(Athlete.builder()
                    .fullName("Athlete " + suffix + " " + i)
                    .cpf(String.format("10000000%03d", (suffix.hashCode() & 0xFF) + i * 10))
                    .birthDate(today.minusYears(22))
                    .address(new Address("Street", "1", "Center", "Quixada", "63900-000"))
                    .phone("88999999999")
                    .gender(Gender.MALE)
                    .status(AthleteStatus.ACTIVE)
                    .build());

            athleteRegistrationRepository.save(AthleteRegistration.builder()
                    .teamRegistration(reg)
                    .athlete(athlete)
                    .jerseyNumber("10")
                    .status(RegistrationStatus.APPROVED)
                    .build());

            regs.add(reg);
        }

        return new SeededCategory(competition, category, regs);
    }

    @Test
    @DisplayName("full GROUPS_AND_PLAYOFFS lifecycle with auto playoff advancement, administrative override, and 3rd place")
    void shouldRunFullGroupsAndPlayoffsLifecycle() {
        var seeded = seedApprovedTeams("GP8", 8);

        var format = stageService.configureFormat(
                seeded.competition().getId(),
                seeded.category().getId(),
                new CategoryFormatConfigureRequest(
                        FormatPreset.GROUPS_AND_PLAYOFFS, false, 2, 2, 4, true, true));

        Long groupStageId = format.stages().get(0).id();
        Long playoffStageId = format.stages().get(1).id();

        LocalDateTime firstRound = LocalDate.now().atTime(18, 0);
        List<Match> groupMatches = stageService.generateStageMatches(
                groupStageId, new StageMatchGenerateRequest(firstRound, 2, "Main Arena"));
        assertThat(groupMatches).hasSize(12); // 2 groups of 4 = 6 + 6

        for (Match m : groupMatches) {
            matchService.changeStatus(m.getId(), MatchStatus.IN_PROGRESS);
            matchService.recordResult(m.getId(), new MatchResultRequest(2, 1));
        }

        var groupStandings = stageService.getStageStandings(groupStageId);
        assertThat(groupStandings.groups()).hasSize(2);
        assertThat(groupStandings.groups().get(0).standings().stream().filter(s -> s.qualified()).count())
                .isEqualTo(2);

        var bracketAfterGroups = stageService.getBracket(playoffStageId);
        assertThat(bracketAfterGroups.status()).isEqualTo(StageStatus.IN_PROGRESS);
        assertThat(bracketAfterGroups.rounds()).hasSize(2);
        var semis = bracketAfterGroups.rounds().get(0).matches();
        assertThat(semis).hasSize(2);
        assertThat(semis.get(0).home()).isNotNull();
        assertThat(semis.get(0).away()).isNotNull();

        // Schedule and play Semi 1 & Semi 2
        stageService.generateStageMatches(playoffStageId,
                new StageMatchGenerateRequest(firstRound.plusDays(10), 3, "Main Arena"));

        Long semi1Id = semis.get(0).matchId();
        Long semi2Id = semis.get(1).matchId();

        matchService.changeStatus(semi1Id, MatchStatus.IN_PROGRESS);
        matchService.recordResult(semi1Id, new MatchResultRequest(1, 0));

        // Override Semi 1 due to post-match irregularity -> away team advances instead
        Long originalAwayId = semis.get(0).away().teamRegistrationId();
        Long originalHomeId = semis.get(0).home().teamRegistrationId();
        matchService.applyAdministrativeDecision(semi1Id,
                new MatchAdministrativeDecisionRequest(null, null, null, null, originalAwayId, "Irregular player"));

        matchService.changeStatus(semi2Id, MatchStatus.IN_PROGRESS);
        matchService.recordResult(semi2Id, new MatchResultRequest(2, 2, 5, 4, null, null));

        var bracketBeforeFinals = stageService.getBracket(playoffStageId);
        var finalRoundMatches = bracketBeforeFinals.rounds().get(1).matches();
        assertThat(finalRoundMatches).hasSize(2);
        var finalMatch = finalRoundMatches.stream().filter(m -> !m.thirdPlace()).findFirst().orElseThrow();
        var thirdPlaceMatch = finalRoundMatches.stream().filter(m -> m.thirdPlace()).findFirst().orElseThrow();

        assertThat(finalMatch.home().teamRegistrationId()).isEqualTo(originalAwayId);
        assertThat(thirdPlaceMatch.home().teamRegistrationId()).isEqualTo(originalHomeId);

        // Finish 3rd place and Final
        matchService.changeStatus(thirdPlaceMatch.matchId(), MatchStatus.IN_PROGRESS);
        matchService.recordResult(thirdPlaceMatch.matchId(), new MatchResultRequest(3, 1));

        matchService.changeStatus(finalMatch.matchId(), MatchStatus.IN_PROGRESS);
        matchService.recordResult(finalMatch.matchId(), new MatchResultRequest(2, 1));

        var finishedBracket = stageService.getBracket(playoffStageId);
        assertThat(finishedBracket.status()).isEqualTo(StageStatus.COMPLETED);
        assertThat(finishedBracket.champion().teamRegistrationId()).isEqualTo(originalAwayId);
        assertThat(finishedBracket.thirdPlace().teamRegistrationId()).isEqualTo(originalHomeId);
    }

    @Test
    @DisplayName("full KNOCKOUT_CUP lifecycle with penalty shootout and mid-tournament automatic walkover")
    void shouldRunKnockoutCupWithPenaltiesAndWithdrawalWalkover() {
        var seeded = seedApprovedTeams("KC8", 8);

        var format = stageService.configureFormat(
                seeded.competition().getId(),
                seeded.category().getId(),
                new CategoryFormatConfigureRequest(
                        FormatPreset.KNOCKOUT_CUP, false, null, null, null, false, true));

        Long cupStageId = format.stages().getFirst().id();
        LocalDateTime firstRound = LocalDate.now().atTime(19, 0);
        stageService.generateStageMatches(cupStageId, new StageMatchGenerateRequest(firstRound, 5, "Cup Stadium"));

        var bracket = stageService.getBracket(cupStageId);
        var quarters = bracket.rounds().get(0).matches();
        assertThat(quarters).hasSize(4);

        // QF1 decided on penalties
        Long qf1Id = quarters.get(0).matchId();
        matchService.changeStatus(qf1Id, MatchStatus.IN_PROGRESS);
        matchService.recordResult(qf1Id, new MatchResultRequest(1, 1, 4, 3, null, null));

        // QF2 team withdraws -> automatic W.O. for opponent
        Long withdrawingTeamRegId = quarters.get(1).home().teamRegistrationId();
        Long survivingTeamRegId = quarters.get(1).away().teamRegistrationId();
        teamRegistrationService.changeStatus(withdrawingTeamRegId, RegistrationStatus.CANCELED);

        Match qf2 = matchRepository.findById(quarters.get(1).matchId()).orElseThrow();
        assertThat(qf2.getStatus()).isEqualTo(MatchStatus.COMPLETED);
        assertThat(qf2.getResolutionType()).isEqualTo(MatchResolutionType.WALKOVER);
        assertThat(qf2.getWinnerRegistration().getId()).isEqualTo(survivingTeamRegId);

        var updatedBracket = stageService.getBracket(cupStageId);
        var semi1 = updatedBracket.rounds().get(1).matches().get(0);
        assertThat(semi1.home().teamRegistrationId()).isEqualTo(quarters.get(0).home().teamRegistrationId());
        assertThat(semi1.away().teamRegistrationId()).isEqualTo(survivingTeamRegId);
    }
}
