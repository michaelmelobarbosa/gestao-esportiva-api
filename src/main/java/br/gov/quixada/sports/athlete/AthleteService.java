package br.gov.quixada.sports.athlete;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.List;
import java.util.Objects;

import br.gov.quixada.sports.athlete.exception.AthleteNotDeletableException;
import br.gov.quixada.sports.athlete.exception.AthleteNotFoundException;
import br.gov.quixada.sports.athlete.exception.CpfAlreadyRegisteredException;
import br.gov.quixada.sports.athlete.exception.InactiveAthleteException;
import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.common.error.ActiveReferenceException;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.registration.AthleteRegistration;
import br.gov.quixada.sports.registration.AthleteRegistrationRepository;
import br.gov.quixada.sports.registration.RegistrationStatus;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.registration.exception.AthleteOutsideCategoryException;
import br.gov.quixada.sports.shared.CpfUtils;
import br.gov.quixada.sports.shared.FullNameUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AthleteService {

    private final AthleteRepository repository;
    private final AthleteRegistrationRepository athleteRegistrationRepository;
    private final Clock clock;


    @Transactional(readOnly = true)
    public Page<Athlete> findAll(String name, AthleteStatus status, Pageable pageable) {
        if (name == null || name.isBlank()) {
            return status == null ? repository.findAll(pageable) : repository.findByStatus(status, pageable);
        }

        var normalizedName = FullNameUtils.normalize(name);
        if (normalizedName.isEmpty()) {
            return Page.empty(pageable);
        }
        return status == null
                ? repository.findByNormalizedFullNameStartingWith(normalizedName, pageable)
                : repository.findByNormalizedFullNameStartingWithAndStatus(normalizedName, status, pageable);
    }

    @Transactional(readOnly = true)
    public Athlete findByIdOrThrowNotFound(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new AthleteNotFoundException("Athlete not found"));
    }

    @Transactional(readOnly = true)
    public Athlete findByCpfOrThrowNotFound(String cpf) {
        return repository.findByCpf(CpfUtils.normalize(cpf))
                .orElseThrow(() -> new AthleteNotFoundException("Athlete not found"));
    }

    @Transactional
    public Athlete save(Athlete athlete) {
        athlete.setNormalizedCpf(athlete.getCpf());
        athlete.setNormalizedFullName(athlete.getFullName());
        athlete.setStatus(AthleteStatus.ACTIVE);
        athlete.setCreatedAt(LocalDateTime.now(clock));

        if (repository.existsByCpf(athlete.getCpf())) {
            throw new CpfAlreadyRegisteredException("CPF already registered");
        }

        try {
            return repository.save(athlete);
        } catch (DataIntegrityViolationException e) {
            // MySQL error 1062 / H2 23505 = duplicate entry (unique CPF constraint)
            Throwable cause = e.getMostSpecificCause();
            if (cause instanceof SQLIntegrityConstraintViolationException sql
                    && (sql.getErrorCode() == 1062 || sql.getErrorCode() == 23505 || "23505".equals(sql.getSQLState()))) {
                throw new CpfAlreadyRegisteredException("CPF already registered");
            }
            throw e;
        }
    }

    /**
     * Physical deletion of the athlete. Allowed only for an INACTIVE record with no
     * registrations that still occupy a slot; registrations that already free a slot
     * (CANCELED/REJECTED) are removed as well.
     */
    @Transactional
    public void hardDelete(Long id) {
        Athlete athlete = findByIdForUpdateOrThrowNotFound(id);

        if (athlete.getStatus() != AthleteStatus.INACTIVE) {
            throw new AthleteNotDeletableException("An active athlete cannot be deleted; deactivate it first");
        }
        if (athleteRegistrationRepository.existsByAthleteIdAndStatusIn(id, RegistrationStatus.OCCUPY_SLOT)) {
            throw new AthleteNotDeletableException(
                    "Athlete has active registrations and cannot be deleted");
        }

        athleteRegistrationRepository.deleteByAthleteIdAndStatusIn(id, RegistrationStatus.FREE_SLOT);
        repository.delete(athlete);
    }

    @Transactional
    public Athlete activate(Long id) {
        Athlete athlete = findByIdForUpdateOrThrowNotFound(id);
        athlete.activate();
        return athlete;
    }

    @Transactional
    public Athlete deactivate(Long id) {
        Athlete athlete = findByIdForUpdateOrThrowNotFound(id);
        if (athleteRegistrationRepository.existsByAthleteIdAndStatusIn(id, RegistrationStatus.OCCUPY_SLOT)) {
            throw new ActiveReferenceException("Athlete has active registrations and cannot be deactivated");
        }
        athlete.deactivate();
        return athlete;
    }

    /**
     * CPF is immutable after creation; editing is blocked when INACTIVE (delegated to the entity).
     */
    @Transactional
    public Athlete update(Long id, Athlete athleteToUpdate) {
        Athlete existingAthlete = findByIdForUpdateOrThrowNotFound(id);
        if (existingAthlete.getStatus() == AthleteStatus.INACTIVE) {
            throw new InactiveAthleteException("Athlete is inactive; reactivate it before editing");
        }
        if (!Objects.equals(existingAthlete.getBirthDate(), athleteToUpdate.getBirthDate())) {
            validateBirthDateAgainstActiveRegistrations(id, athleteToUpdate.getBirthDate());
        }
        existingAthlete.updateDetails(
                athleteToUpdate.getFullName(),
                athleteToUpdate.getBirthDate(),
                athleteToUpdate.getAddress(),
                athleteToUpdate.getPhone(),
                athleteToUpdate.getGender()
        );
        return existingAthlete;
    }

    private Athlete findByIdForUpdateOrThrowNotFound(Long id) {
        return repository.findByIdForUpdate(id)
                .orElseThrow(() -> new AthleteNotFoundException("Athlete not found"));
    }

    private void validateBirthDateAgainstActiveRegistrations(Long athleteId, LocalDate newBirthDate) {
        List<AthleteRegistration> registrations =
                athleteRegistrationRepository.findByAthleteIdAndStatusIn(athleteId, RegistrationStatus.OCCUPY_SLOT);
        LocalDate today = LocalDate.now(clock);
        for (AthleteRegistration ar : registrations) {
            TeamRegistration tr = ar.getTeamRegistration();
            if (tr == null) {
                continue;
            }
            if (tr.getCompetition() != null) {
                CompetitionStatus compStatus = tr.getCompetition().calculateStatus(today);
                if (compStatus == CompetitionStatus.COMPLETED || compStatus == CompetitionStatus.CANCELED) {
                    continue;
                }
            }
            Category category = tr.getCategory();
            if (category == null) {
                continue;
            }
            if (newBirthDate == null) {
                throw new AthleteOutsideCategoryException(
                        "Athlete birth date is required while enrolled in active registrations");
            }
            LocalDate referenceDate = (tr.getCompetition() != null && tr.getCompetition().getStartDate() != null)
                    ? tr.getCompetition().getStartDate()
                    : today;
            int age = Period.between(newBirthDate, referenceDate).getYears();
            if (age < category.getMinAge() || age > category.getMaxAge()) {
                throw new AthleteOutsideCategoryException(
                        "Athlete birth date violates the age range of an active registration ("
                                + category.getName() + ": " + category.getMinAge() + "-" + category.getMaxAge() + ")");
            }
        }
    }
}
