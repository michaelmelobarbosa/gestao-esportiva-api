package br.gov.quixada.sports.modality;

import br.gov.quixada.sports.common.error.ActiveReferenceException;
import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.modality.exception.InactiveModalityException;
import br.gov.quixada.sports.modality.exception.ModalityAlreadyExistsException;
import br.gov.quixada.sports.modality.exception.ModalityNotFoundException;
import br.gov.quixada.sports.team.TeamRepository;
import br.gov.quixada.sports.team.TeamStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class ModalityService {

    private final ModalityRepository repository;
    private final TeamRepository teamRepository;
    private final CompetitionRepository competitionRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<Modality> findAll(String name, ModalityStatus status, Pageable pageable) {
        if (name == null || name.isBlank()) {
            return status == null ? repository.findAll(pageable) : repository.findByStatus(status, pageable);
        }
        return status == null
                ? repository.findByNameContainingIgnoreCase(name, pageable)
                : repository.findByNameContainingIgnoreCaseAndStatus(name, status, pageable);
    }

    @Transactional(readOnly = true)
    public Modality findByIdOrThrowNotFound(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ModalityNotFoundException("Modality not found"));
    }

    @Transactional
    public Modality save(Modality modality) {
        modality.normalizeName();
        if (modality.getName() != null && repository.existsByNameIgnoreCase(modality.getName())) {
            throw new ModalityAlreadyExistsException("Modality with this name already exists");
        }
        modality.setStatus(ModalityStatus.ACTIVE);
        try {
            return repository.saveAndFlush(modality);
        } catch (DataIntegrityViolationException e) {
            throw translateUniquenessViolation(e);
        }
    }

    @Transactional
    public Modality activate(Long id) {
        Modality modality = findByIdOrThrowNotFound(id);
        modality.activate();
        return modality;
    }

    @Transactional
    public Modality deactivate(Long id) {
        Modality modality = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new ModalityNotFoundException("Modality not found"));
        boolean hasActiveTeam = teamRepository.existsByModalityIdAndStatus(id, TeamStatus.ACTIVE);
        boolean hasActiveCompetition = competitionRepository.existsByModalityIdAndStatusNotAndEndDateGreaterThanEqual(
                id, CompetitionStatus.CANCELED, LocalDate.now(clock));
        if (hasActiveTeam || hasActiveCompetition) {
            throw new ActiveReferenceException("Modality has active teams or competitions and cannot be deactivated");
        }
        modality.deactivate();
        return modality;
    }

    /** Updates mutable data only (name). Editing is blocked when INACTIVE. */
    @Transactional
    public Modality update(Long id, Modality modalityToUpdate) {
        Modality existingModality = findByIdOrThrowNotFound(id);
        if (existingModality.getStatus() == ModalityStatus.INACTIVE) {
            throw new InactiveModalityException("Modality is inactive; reactivate it before editing");
        }
        String normalizedName = modalityToUpdate.getName() != null ? modalityToUpdate.getName().trim() : null;
        if (normalizedName != null && repository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
            throw new ModalityAlreadyExistsException("Modality with this name already exists");
        }
        existingModality.updateDetails(normalizedName);
        try {
            repository.flush();
        } catch (DataIntegrityViolationException e) {
            throw translateUniquenessViolation(e);
        }
        return existingModality;
    }

    private RuntimeException translateUniquenessViolation(DataIntegrityViolationException e) {
        Throwable cause = e.getMostSpecificCause();
        String message = cause != null ? cause.getMessage() : e.getMessage();
        if (message != null && message.contains("uk_db_modality_name")) {
            return new ModalityAlreadyExistsException("Modality with this name already exists");
        }
        if (cause instanceof SQLIntegrityConstraintViolationException sql
                && (sql.getErrorCode() == 1062 || sql.getErrorCode() == 23505 || "23505".equals(sql.getSQLState()))) {
            return new ModalityAlreadyExistsException("Modality with this name already exists");
        }
        return e;
    }
}
