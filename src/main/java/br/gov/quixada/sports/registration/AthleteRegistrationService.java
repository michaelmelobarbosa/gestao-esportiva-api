package br.gov.quixada.sports.registration;

import br.gov.quixada.sports.athlete.Athlete;
import br.gov.quixada.sports.athlete.AthleteRepository;
import br.gov.quixada.sports.athlete.AthleteStatus;
import br.gov.quixada.sports.athlete.exception.AthleteNotFoundException;
import br.gov.quixada.sports.athlete.exception.InactiveAthleteException;
import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.category.CategoryStatus;
import br.gov.quixada.sports.category.exception.InactiveCategoryException;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.competition.exception.CompetitionNotEditableException;
import br.gov.quixada.sports.registration.exception.AthleteOutsideCategoryException;
import br.gov.quixada.sports.registration.exception.AthleteAlreadyRegisteredException;
import br.gov.quixada.sports.registration.exception.AthleteRegistrationNotFoundException;
import br.gov.quixada.sports.registration.exception.TeamRegistrationNotFoundException;
import br.gov.quixada.sports.registration.exception.InvalidRegistrationException;
import br.gov.quixada.sports.registration.exception.JerseyNumberAlreadyUsedException;
import br.gov.quixada.sports.registration.exception.InvalidStatusTransitionException;
import br.gov.quixada.sports.registration.exception.LastActiveAthleteException;
import br.gov.quixada.sports.registration.exception.RegistrationClosedException;
import br.gov.quixada.sports.registration.exception.RosterLimitExceededException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AthleteRegistrationService {

    private final AthleteRegistrationRepository repository;
    private final TeamRegistrationRepository teamRegistrationRepository;
    private final AthleteRepository athleteRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<AthleteRegistration> findAll(Long teamRegistrationId, RegistrationStatus status, Pageable pageable) {
        if (teamRegistrationId == null) {
            return status == null ? repository.findAll(pageable) : repository.findByStatus(status, pageable);
        }
        return status == null
                ? repository.findByTeamRegistrationId(teamRegistrationId, pageable)
                : repository.findByTeamRegistrationIdAndStatus(teamRegistrationId, status, pageable);
    }

    @Transactional(readOnly = true)
    public AthleteRegistration findByIdOrThrowNotFound(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new AthleteRegistrationNotFoundException("Athlete registration not found"));
    }

    @Transactional
    public AthleteRegistration save(AthleteRegistration registration, Long teamRegistrationId, Long athleteId) {
        TeamRegistration teamRegistration = findTeamRegistrationForUpdate(teamRegistrationId);
        Athlete athlete = findAthlete(athleteId);

        validateOpenCompetition(teamRegistration.getCompetition());
        validateActiveTeamRegistration(teamRegistration);
        validateActiveAthlete(athlete);
        validateActiveCategory(teamRegistration.getCategory());
        validateSlots(teamRegistrationId, teamRegistration.getCompetition().getId(), athleteId,
                registration.getJerseyNumber(), null);
        validateRosterCeiling(teamRegistrationId, teamRegistration.getCategory(), false);
        validateAge(athlete, teamRegistration.getCategory(), teamRegistration.getCompetition());

        registration.setTeamRegistration(teamRegistration);
        registration.setAthlete(athlete);
        registration.setStatus(RegistrationStatus.PENDING);
        registration.setRegistrationDate(LocalDateTime.now(clock));
        try {
            return repository.saveAndFlush(registration);
        } catch (DataIntegrityViolationException e) {
            throw translateUniquenessViolation(e);
        }
    }

    @Transactional
    public AthleteRegistration changeStatus(Long id, RegistrationStatus status) {
        AthleteRegistration registration = findByIdOrThrowNotFound(id);

        if (registration.getStatus() == status) {
            return registration;
        }
        if (!registration.getStatus().canTransitionTo(status)) {
            throw new InvalidStatusTransitionException(
                    "Invalid status transition: " + registration.getStatus() + " -> " + status);
        }

        TeamRegistration teamRegistration = registration.getTeamRegistration();
        validateEditableCompetition(teamRegistration != null ? teamRegistration.getCompetition() : null);

        if (status == RegistrationStatus.APPROVED && teamRegistration != null) {
            validateActiveTeamRegistration(teamRegistration);
        }

        validateLastAthleteRemoval(registration, status);

        if (status == RegistrationStatus.PENDING) {
            revalidateReactivation(registration);
        }

        registration.changeStatus(status, LocalDateTime.now(clock));
        if (status == RegistrationStatus.PENDING) {
            try {
                return repository.saveAndFlush(registration);
            } catch (DataIntegrityViolationException e) {
                throw translateUniquenessViolation(e);
            }
        }
        return registration;
    }

    /**
     * Free-form communication field: can be set, changed, or cleared in any
     * status, without business checks.
     */
    @Transactional
    public AthleteRegistration updateNotes(Long id, String notes) {
        AthleteRegistration registration = findByIdOrThrowNotFound(id);
        registration.updateNotes(notes);
        return registration;
    }

    @Transactional
    public AthleteRegistration update(Long id, String jerseyNumber) {
        AthleteRegistration registration = findByIdOrThrowNotFound(id);

        if (registration.getStatus() != RegistrationStatus.PENDING
                && registration.getStatus() != RegistrationStatus.APPROVED) {
            throw new InvalidStatusTransitionException("Only PENDING or APPROVED athlete registrations can be edited");
        }
        TeamRegistration teamRegistration = registration.getTeamRegistration();
        if (teamRegistration != null) {
            validateActiveTeamRegistration(teamRegistration);
            validateEditableCompetition(teamRegistration.getCompetition());
        }

        if (jerseyNumber.equals(registration.getJerseyNumber())) {
            return registration;
        }

        Long teamRegistrationId = teamRegistration.getId();
        if (repository.existsByTeamRegistrationIdAndJerseyNumberAndIdNotAndStatusIn(
                teamRegistrationId, jerseyNumber, id, RegistrationStatus.OCCUPY_SLOT)) {
            throw new JerseyNumberAlreadyUsedException("Jersey number already used in this registration");
        }

        registration.updateDetails(jerseyNumber);
        try {
            return repository.saveAndFlush(registration);
        } catch (DataIntegrityViolationException e) {
            throw translateUniquenessViolation(e);
        }
    }

    private void revalidateReactivation(AthleteRegistration registration) {
        var teamRegistration = registration.getTeamRegistration();
        validateOpenCompetition(teamRegistration.getCompetition());
        validateActiveTeamRegistration(teamRegistration);
        validateActiveAthlete(registration.getAthlete());
        validateActiveCategory(teamRegistration.getCategory());
        validateSlots(teamRegistration.getId(), teamRegistration.getCompetition().getId(),
                registration.getAthlete().getId(), registration.getJerseyNumber(), registration.getId());
        validateRosterCeiling(teamRegistration.getId(), teamRegistration.getCategory(),
                registration.getStatus().occupiesSlot());
        validateAge(registration.getAthlete(), teamRegistration.getCategory(), teamRegistration.getCompetition());
    }

    private void validateRosterCeiling(Long teamRegistrationId, Category category, boolean alreadyOccupiesSlot) {
        if (category == null || category.getMaxAthletes() == null) {
            return;
        }
        int maxAthletes = category.getMaxAthletes();
        long currentCount = repository.countByTeamRegistrationIdAndStatusIn(
                teamRegistrationId, RegistrationStatus.OCCUPY_SLOT);
        boolean exceeded = alreadyOccupiesSlot ? currentCount > maxAthletes : currentCount >= maxAthletes;
        if (exceeded) {
            throw new RosterLimitExceededException(
                    "Team roster has reached the category maximum of " + maxAthletes + " athletes");
        }
    }

    private void validateEditableCompetition(Competition competition) {
        if (competition == null) {
            return;
        }
        CompetitionStatus competitionStatus = competition.calculateStatus(LocalDate.now(clock));
        if (competitionStatus == CompetitionStatus.COMPLETED || competitionStatus == CompetitionStatus.CANCELED) {
            throw new CompetitionNotEditableException(
                    "A canceled or completed competition does not allow registration changes");
        }
    }

    private RuntimeException translateUniquenessViolation(DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        if (message != null && message.contains("uk_athlete_registration_jersey_active")) {
            return new JerseyNumberAlreadyUsedException("Jersey number already used in this registration");
        }
        if (message != null && message.contains("uk_athlete_registration_athlete_active")) {
            return new AthleteAlreadyRegisteredException("Athlete is already registered on this team");
        }
        return e;
    }

    private void validateSlots(Long teamRegistrationId, Long competitionId, Long athleteId,
                              String jerseyNumber, Long ignoredId) {
        boolean duplicateAthlete = ignoredId == null
                ? repository.existsByTeamRegistrationIdAndAthleteIdAndStatusIn(
                        teamRegistrationId, athleteId, RegistrationStatus.OCCUPY_SLOT)
                : repository.existsByTeamRegistrationIdAndAthleteIdAndIdNotAndStatusIn(
                        teamRegistrationId, athleteId, ignoredId, RegistrationStatus.OCCUPY_SLOT);
        if (duplicateAthlete) {
            throw new AthleteAlreadyRegisteredException("Athlete is already registered on this team");
        }

        boolean athleteOnAnotherTeam = ignoredId == null
                ? repository.existsByTeamRegistrationCompetitionIdAndAthleteIdAndStatusIn(
                        competitionId, athleteId, RegistrationStatus.OCCUPY_SLOT)
                : repository.existsByTeamRegistrationCompetitionIdAndAthleteIdAndIdNotAndStatusIn(
                        competitionId, athleteId, ignoredId, RegistrationStatus.OCCUPY_SLOT);
        if (athleteOnAnotherTeam) {
            throw new AthleteAlreadyRegisteredException("Athlete is already registered on another team in this competition");
        }

        boolean duplicateJersey = ignoredId == null
                ? repository.existsByTeamRegistrationIdAndJerseyNumberAndStatusIn(
                        teamRegistrationId, jerseyNumber, RegistrationStatus.OCCUPY_SLOT)
                : repository.existsByTeamRegistrationIdAndJerseyNumberAndIdNotAndStatusIn(
                        teamRegistrationId, jerseyNumber, ignoredId, RegistrationStatus.OCCUPY_SLOT);
        if (duplicateJersey) {
            throw new JerseyNumberAlreadyUsedException("Jersey number already used in this registration");
        }
    }

    private void validateLastAthleteRemoval(AthleteRegistration registration, RegistrationStatus newStatus) {
        boolean removesActive = newStatus == RegistrationStatus.CANCELED
                || newStatus == RegistrationStatus.INACTIVE
                || newStatus == RegistrationStatus.REJECTED;
        boolean wasActive = registration.getStatus() == RegistrationStatus.PENDING
                || registration.getStatus() == RegistrationStatus.APPROVED;

        if (!removesActive || !wasActive) {
            return;
        }

        var teamRegistration = registration.getTeamRegistration();
        if (teamRegistration == null || teamRegistration.getStatus() != RegistrationStatus.APPROVED) {
            return;
        }

        Category category = teamRegistration.getCategory();
        int minAthletes = category != null ? category.effectiveMinAthletes() : 1;
        long activeAthletes = repository.countByTeamRegistrationIdAndStatusIn(
                teamRegistration.getId(), List.of(RegistrationStatus.PENDING, RegistrationStatus.APPROVED));
        if (activeAthletes <= minAthletes) {
            String message = minAthletes == 1
                    ? "An approved team must keep at least one active athlete"
                    : "An approved team must keep at least " + minAthletes + " active athletes";
            throw new LastActiveAthleteException(message);
        }
    }

    private void validateActiveAthlete(Athlete athlete) {
        if (athlete.getStatus() != AthleteStatus.ACTIVE) {
            throw new InactiveAthleteException("An inactive athlete cannot be registered");
        }
    }

    private void validateActiveCategory(Category category) {
        if (category.getStatus() != CategoryStatus.ACTIVE) {
            throw new InactiveCategoryException("An inactive category cannot receive registrations");
        }
    }

    private void validateOpenCompetition(Competition competition) {
        if (competition.calculateStatus(LocalDate.now(clock)) != CompetitionStatus.REGISTRATION_OPEN) {
            throw new RegistrationClosedException("Competition registration is not open");
        }
    }

    private void validateActiveTeamRegistration(TeamRegistration teamRegistration) {
        if (teamRegistration.getStatus() != RegistrationStatus.PENDING
                && teamRegistration.getStatus() != RegistrationStatus.APPROVED) {
            throw new InvalidRegistrationException("Team registration is not active");
        }
    }

    private void validateAge(Athlete athlete, Category category, Competition competition) {
        if (athlete.getBirthDate() == null) return;
        LocalDate referenceDate = (competition != null && competition.getStartDate() != null)
                ? competition.getStartDate()
                : LocalDate.now(clock);
        int age = Period.between(athlete.getBirthDate(), referenceDate).getYears();
        if (age < category.getMinAge() || age > category.getMaxAge()) {
            throw new AthleteOutsideCategoryException("Athlete age is outside the category age range");
        }
    }

    private TeamRegistration findTeamRegistrationForUpdate(Long id) {
        return teamRegistrationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new TeamRegistrationNotFoundException("Team registration not found"));
    }

    private Athlete findAthlete(Long id) {
        return athleteRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AthleteNotFoundException("Athlete not found"));
    }
}
