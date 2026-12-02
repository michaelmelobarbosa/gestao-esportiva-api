package br.gov.quixada.sports.registration;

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
import br.gov.quixada.sports.competition.CompetitionService;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.match.Match;
import br.gov.quixada.sports.match.MatchRepository;
import br.gov.quixada.sports.match.MatchStatus;
import br.gov.quixada.sports.modality.Modality;
import br.gov.quixada.sports.modality.ModalityRepository;
import br.gov.quixada.sports.modality.ModalityStatus;
import br.gov.quixada.sports.shared.Address;
import br.gov.quixada.sports.shared.Gender;
import br.gov.quixada.sports.team.Team;
import br.gov.quixada.sports.team.TeamRepository;
import br.gov.quixada.sports.team.TeamStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@DisplayName("Cascade cancellation JPA persistence")
class CascadeCancellationPersistenceTest {

    @Autowired
    private CompetitionService competitionService;

    @Autowired
    private TeamRegistrationService teamRegistrationService;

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
    private MatchRepository matchRepository;

    private record Fixture(
            Competition competition,
            TeamRegistration homeTeamRegistration,
            TeamRegistration awayTeamRegistration,
            AthleteRegistration homeAthleteRegistration,
            AthleteRegistration awayAthleteRegistration,
            Match match
    ) {
    }

    @AfterEach
    void tearDown() {
        matchRepository.deleteAll();
        athleteRegistrationRepository.deleteAll();
        teamRegistrationRepository.deleteAll();
        athleteRepository.deleteAll();
        teamRepository.deleteAll();
        clubRepository.deleteAll();
        categoryRepository.deleteAll();
        competitionRepository.deleteAll();
        modalityRepository.deleteAll();
    }

    private Fixture createFixture() {
        LocalDate today = LocalDate.now();
        Modality modality = modalityRepository.save(Modality.builder()
                .name("Futsal")
                .status(ModalityStatus.ACTIVE)
                .build());

        Competition competition = competitionRepository.save(Competition.builder()
                .name("Copa Cascade")
                .year(today.getYear())
                .modality(modality)
                .registrationStartDate(today.minusDays(5))
                .registrationEndDate(today.plusDays(5))
                .startDate(today.plusDays(6))
                .endDate(today.plusDays(30))
                .status(CompetitionStatus.REGISTRATION_OPEN)
                .build());

        Category category = categoryRepository.save(Category.builder()
                .name("Principal")
                .minAge(18)
                .maxAge(40)
                .minAthletes(1)
                .maxAthletes(15)
                .competition(competition)
                .status(CategoryStatus.ACTIVE)
                .build());

        Club club = clubRepository.save(Club.builder()
                .name("Clube Quixada")
                .manager("Diretor")
                .phone("88999999999")
                .address(new Address("Rua A", "10", "Centro", "Quixada", "63900-000"))
                .status(ClubStatus.ACTIVE)
                .build());

        Team homeTeam = teamRepository.save(Team.builder()
                .name("Time Casa")
                .club(club)
                .modality(modality)
                .manager("Tecnico Casa")
                .status(TeamStatus.ACTIVE)
                .build());

        Team awayTeam = teamRepository.save(Team.builder()
                .name("Time Visitante")
                .club(club)
                .modality(modality)
                .manager("Tecnico Visitante")
                .status(TeamStatus.ACTIVE)
                .build());

        TeamRegistration homeReg = teamRegistrationRepository.save(TeamRegistration.builder()
                .competition(competition)
                .category(category)
                .team(homeTeam)
                .status(RegistrationStatus.APPROVED)
                .build());

        TeamRegistration awayReg = teamRegistrationRepository.save(TeamRegistration.builder()
                .competition(competition)
                .category(category)
                .team(awayTeam)
                .status(RegistrationStatus.APPROVED)
                .build());

        Athlete homeAthlete = athleteRepository.save(Athlete.builder()
                .fullName("Atleta Casa")
                .cpf("52998224725")
                .birthDate(today.minusYears(22))
                .address(new Address("Rua B", "20", "Centro", "Quixada", "63900-000"))
                .phone("88988888888")
                .gender(Gender.MALE)
                .status(AthleteStatus.ACTIVE)
                .build());

        Athlete awayAthlete = athleteRepository.save(Athlete.builder()
                .fullName("Atleta Visitante")
                .cpf("11144477735")
                .birthDate(today.minusYears(23))
                .address(new Address("Rua C", "30", "Centro", "Quixada", "63900-000"))
                .phone("88977777777")
                .gender(Gender.MALE)
                .status(AthleteStatus.ACTIVE)
                .build());

        AthleteRegistration homeAthReg = athleteRegistrationRepository.save(AthleteRegistration.builder()
                .athlete(homeAthlete)
                .teamRegistration(homeReg)
                .jerseyNumber("10")
                .status(RegistrationStatus.APPROVED)
                .build());

        AthleteRegistration awayAthReg = athleteRegistrationRepository.save(AthleteRegistration.builder()
                .athlete(awayAthlete)
                .teamRegistration(awayReg)
                .jerseyNumber("9")
                .status(RegistrationStatus.APPROVED)
                .build());

        Match match = matchRepository.save(Match.builder()
                .round(1)
                .scheduledAt(LocalDateTime.of(today.plusDays(10), java.time.LocalTime.of(19, 0)))
                .venue("Ginasio")
                .homeRegistration(homeReg)
                .awayRegistration(awayReg)
                .status(MatchStatus.SCHEDULED)
                .build());

        return new Fixture(competition, homeReg, awayReg, homeAthReg, awayAthReg, match);
    }

    @Test
    @DisplayName("team registration cancellation flushes team, athletes, and matches to the database")
    void shouldPersistTeamRegistrationCancellationCascade() {
        var fixture = createFixture();

        teamRegistrationService.changeStatus(fixture.homeTeamRegistration().getId(), RegistrationStatus.CANCELED);

        TeamRegistration persistedTeam = teamRegistrationRepository
                .findById(fixture.homeTeamRegistration().getId()).orElseThrow();
        AthleteRegistration persistedAthlete = athleteRegistrationRepository
                .findById(fixture.homeAthleteRegistration().getId()).orElseThrow();
        Match persistedMatch = matchRepository.findById(fixture.match().getId()).orElseThrow();
        TeamRegistration untouchedAwayTeam = teamRegistrationRepository
                .findById(fixture.awayTeamRegistration().getId()).orElseThrow();

        assertThat(persistedTeam.getStatus()).isEqualTo(RegistrationStatus.CANCELED);
        assertThat(persistedTeam.getCanceledAt()).isNotNull();
        assertThat(persistedAthlete.getStatus()).isEqualTo(RegistrationStatus.CANCELED);
        assertThat(persistedAthlete.getCanceledAt()).isNotNull();
        assertThat(persistedMatch.getStatus()).isEqualTo(MatchStatus.CANCELED);
        assertThat(persistedMatch.getCanceledAt()).isNotNull();
        assertThat(untouchedAwayTeam.getStatus()).isEqualTo(RegistrationStatus.APPROVED);
    }

    @Test
    @DisplayName("team registration deactivation flushes team, athletes, and canceled matches to the database")
    void shouldPersistTeamRegistrationDeactivationCascade() {
        var fixture = createFixture();

        teamRegistrationService.changeStatus(fixture.homeTeamRegistration().getId(), RegistrationStatus.INACTIVE);

        TeamRegistration persistedTeam = teamRegistrationRepository
                .findById(fixture.homeTeamRegistration().getId()).orElseThrow();
        AthleteRegistration persistedAthlete = athleteRegistrationRepository
                .findById(fixture.homeAthleteRegistration().getId()).orElseThrow();
        Match persistedMatch = matchRepository.findById(fixture.match().getId()).orElseThrow();

        assertThat(persistedTeam.getStatus()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(persistedTeam.getCanceledAt()).isNull();
        assertThat(persistedAthlete.getStatus()).isEqualTo(RegistrationStatus.INACTIVE);
        assertThat(persistedAthlete.getCanceledAt()).isNull();
        assertThat(persistedMatch.getStatus()).isEqualTo(MatchStatus.CANCELED);
        assertThat(persistedMatch.getCanceledAt()).isNotNull();
    }

    @Test
    @DisplayName("competition cancellation flushes competition, teams, athletes, and matches to the database")
    void shouldPersistCompetitionCancellationCascade() {
        var fixture = createFixture();

        competitionService.changeStatus(fixture.competition().getId(), CompetitionStatus.CANCELED);

        Competition persistedCompetition = competitionRepository
                .findById(fixture.competition().getId()).orElseThrow();
        TeamRegistration persistedHomeTeam = teamRegistrationRepository
                .findById(fixture.homeTeamRegistration().getId()).orElseThrow();
        TeamRegistration persistedAwayTeam = teamRegistrationRepository
                .findById(fixture.awayTeamRegistration().getId()).orElseThrow();
        AthleteRegistration persistedHomeAthlete = athleteRegistrationRepository
                .findById(fixture.homeAthleteRegistration().getId()).orElseThrow();
        AthleteRegistration persistedAwayAthlete = athleteRegistrationRepository
                .findById(fixture.awayAthleteRegistration().getId()).orElseThrow();
        Match persistedMatch = matchRepository.findById(fixture.match().getId()).orElseThrow();

        assertThat(persistedCompetition.getStatus()).isEqualTo(CompetitionStatus.CANCELED);
        assertThat(persistedCompetition.getCanceledAt()).isNotNull();
        assertThat(persistedHomeTeam.getStatus()).isEqualTo(RegistrationStatus.CANCELED);
        assertThat(persistedHomeTeam.getCanceledAt()).isNotNull();
        assertThat(persistedAwayTeam.getStatus()).isEqualTo(RegistrationStatus.CANCELED);
        assertThat(persistedAwayTeam.getCanceledAt()).isNotNull();
        assertThat(persistedHomeAthlete.getStatus()).isEqualTo(RegistrationStatus.CANCELED);
        assertThat(persistedHomeAthlete.getCanceledAt()).isNotNull();
        assertThat(persistedAwayAthlete.getStatus()).isEqualTo(RegistrationStatus.CANCELED);
        assertThat(persistedAwayAthlete.getCanceledAt()).isNotNull();
        assertThat(persistedMatch.getStatus()).isEqualTo(MatchStatus.CANCELED);
        assertThat(persistedMatch.getCanceledAt()).isNotNull();
    }
}