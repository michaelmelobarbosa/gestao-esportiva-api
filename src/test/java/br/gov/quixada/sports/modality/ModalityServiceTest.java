package br.gov.quixada.sports.modality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import br.gov.quixada.sports.competition.CompetitionRepository;
import br.gov.quixada.sports.competition.CompetitionStatus;
import br.gov.quixada.sports.team.TeamRepository;
import br.gov.quixada.sports.common.error.ActiveReferenceException;
import br.gov.quixada.sports.team.TeamStatus;
import br.gov.quixada.sports.modality.exception.InactiveModalityException;
import br.gov.quixada.sports.modality.exception.ModalityAlreadyExistsException;
import br.gov.quixada.sports.modality.exception.ModalityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
@DisplayName("ModalityService")
class ModalityServiceTest {

    private static final Pageable PAGEABLE = PageRequest.of(0, 10);
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    @Mock
    private ModalityRepository repository;

    @Mock
    private TeamRepository teamRepository;

    @Mock
    private CompetitionRepository competitionRepository;

    private Clock clock;
    private ModalityService service;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneId.of("America/Fortaleza"));
        service = new ModalityService(repository, teamRepository, competitionRepository, clock);
    }

    private Modality aModality(ModalityStatus status) {
        return Modality.builder()
                .name("Soccer")
                .status(status)
                .build();
    }

    @Nested
    @DisplayName("findAll")
    class FindAll {

        @Test
        @DisplayName("should find all when name is null")
        void shouldFindAllWhenNameIsNull() {
            Page<Modality> expected = Page.empty();
            when(repository.findAll(PAGEABLE)).thenReturn(expected);

            Page<Modality> result = service.findAll(null, null, PAGEABLE);

            assertThat(result).isSameAs(expected);
            verify(repository).findAll(PAGEABLE);
            verify(repository, never()).findByNameContainingIgnoreCase(anyString(), any(Pageable.class));
        }

        @Test
        @DisplayName("should find all when name is blank")
        void shouldFindAllWhenNameIsBlank() {
            Page<Modality> expected = Page.empty();
            when(repository.findAll(PAGEABLE)).thenReturn(expected);

            Page<Modality> result = service.findAll("   ", null, PAGEABLE);

            assertThat(result).isSameAs(expected);
            verify(repository).findAll(PAGEABLE);
            verify(repository, never()).findByNameContainingIgnoreCase(anyString(), any(Pageable.class));
        }

        @Test
        @DisplayName("should filter by name when provided")
        void shouldFilterByNameWhenProvided() {
            Page<Modality> expected = Page.empty();
            when(repository.findByNameContainingIgnoreCase("futebol", PAGEABLE)).thenReturn(expected);

            Page<Modality> result = service.findAll("futebol", null, PAGEABLE);

            assertThat(result).isSameAs(expected);
            verify(repository).findByNameContainingIgnoreCase("futebol", PAGEABLE);
            verify(repository, never()).findAll(any(Pageable.class));
        }
    }

    @Nested
    @DisplayName("findByIdOrThrowNotFound")
    class FindByIdOrThrowNotFound {

        @Test
        @DisplayName("should return the modality when it exists")
        void shouldReturnModalityWhenItExists() {
            Modality modality = aModality(ModalityStatus.ACTIVE);
            when(repository.findById(1L)).thenReturn(Optional.of(modality));

            Modality result = service.findByIdOrThrowNotFound(1L);

            assertThat(result).isSameAs(modality);
            verify(repository).findById(1L);
        }

        @Test
        @DisplayName("should throw ModalityNotFoundException when it does not exist")
        void shouldThrowNotFoundWhenItDoesNotExist() {
            assertThatThrownBy(() -> service.findByIdOrThrowNotFound(99L))
                    .isInstanceOf(ModalityNotFoundException.class)
                    .hasMessage("Modality not found");
        }
    }

    @Nested
    @DisplayName("save")
    class Save {

        @Test
        @DisplayName("should normalize name, force ACTIVE status and save")
        void shouldForceActiveStatusAndSave() {
            Modality modality = Modality.builder().name("  Soccer  ").status(ModalityStatus.INACTIVE).build();
            when(repository.existsByNameIgnoreCase("Soccer")).thenReturn(false);
            when(repository.saveAndFlush(any(Modality.class))).thenAnswer(invocation -> invocation.getArgument(0));

            Modality saved = service.save(modality);

            assertThat(saved).isSameAs(modality);
            assertThat(saved.getName()).isEqualTo("Soccer");
            assertThat(saved.getStatus()).isEqualTo(ModalityStatus.ACTIVE);
            verify(repository).saveAndFlush(modality);
        }

        @Test
        @DisplayName("should throw ModalityAlreadyExistsException when name already exists ignoring case")
        void shouldThrowWhenNameAlreadyExists() {
            Modality modality = Modality.builder().name("  soccer ").build();
            when(repository.existsByNameIgnoreCase("soccer")).thenReturn(true);

            assertThatThrownBy(() -> service.save(modality))
                    .isInstanceOf(ModalityAlreadyExistsException.class)
                    .hasMessage("Modality with this name already exists");

            verify(repository, never()).saveAndFlush(any(Modality.class));
        }

        @Test
        @DisplayName("should translate concurrent unique constraint violation on save")
        void shouldTranslateConstraintViolationOnSave() {
            Modality modality = aModality(ModalityStatus.ACTIVE);
            when(repository.existsByNameIgnoreCase("Soccer")).thenReturn(false);
            when(repository.saveAndFlush(any(Modality.class))).thenThrow(new DataIntegrityViolationException(
                    "Duplicate", new SQLIntegrityConstraintViolationException(
                            "Duplicate entry 'Soccer' for key 'db_modality.uk_db_modality_name'", "23000", 1062)));

            assertThatThrownBy(() -> service.save(modality))
                    .isInstanceOf(ModalityAlreadyExistsException.class)
                    .hasMessage("Modality with this name already exists");
        }
    }

    @Nested
    @DisplayName("activate / deactivate")
    class ActivateDeactivate {

        @Test
        @DisplayName("should activate when INACTIVE")
        void shouldActivateWhenInactive() {
            Modality modality = aModality(ModalityStatus.INACTIVE);
            when(repository.findById(1L)).thenReturn(Optional.of(modality));

            Modality result = service.activate(1L);

            assertThat(result.getStatus()).isEqualTo(ModalityStatus.ACTIVE);
            verify(repository, never()).save(any(Modality.class));
        }

        @Test
        @DisplayName("should keep ACTIVE when already ACTIVE (idempotent)")
        void shouldKeepActiveWhenAlreadyActive() {
            Modality modality = aModality(ModalityStatus.ACTIVE);
            when(repository.findById(1L)).thenReturn(Optional.of(modality));

            Modality result = service.activate(1L);

            assertThat(result.getStatus()).isEqualTo(ModalityStatus.ACTIVE);
            verify(repository, never()).save(any(Modality.class));
        }

        @Test
        @DisplayName("should throw ModalityNotFoundException when activating a nonexistent id")
        void shouldThrowNotFoundWhenActivatingNonexistentId() {
            assertThatThrownBy(() -> service.activate(1L))
                    .isInstanceOf(ModalityNotFoundException.class)
                    .hasMessage("Modality not found");
        }

        @Test
        @DisplayName("should deactivate when ACTIVE")
        void shouldDeactivateWhenActive() {
            Modality modality = aModality(ModalityStatus.ACTIVE);
            when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(modality));

            Modality result = service.deactivate(1L);

            assertThat(result.getStatus()).isEqualTo(ModalityStatus.INACTIVE);
            verify(repository, never()).save(any(Modality.class));
        }

        @Test
        @DisplayName("should keep INACTIVE when already INACTIVE (idempotent)")
        void shouldKeepInactiveWhenAlreadyInactive() {
            Modality modality = aModality(ModalityStatus.INACTIVE);
            when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(modality));

            Modality result = service.deactivate(1L);

            assertThat(result.getStatus()).isEqualTo(ModalityStatus.INACTIVE);
            verify(repository, never()).save(any(Modality.class));
        }

        @Test
        @DisplayName("should throw ModalityNotFoundException when deactivating a nonexistent id")
        void shouldThrowNotFoundWhenDeactivatingNonexistentId() {
            assertThatThrownBy(() -> service.deactivate(1L))
                    .isInstanceOf(ModalityNotFoundException.class)
                    .hasMessage("Modality not found");
        }
    }

    @Nested
    @DisplayName("update")
    class Update {

        @Test
        @DisplayName("should copy the trimmed name and flush without save")
        void shouldUpdateNameWhenActive() {
            Modality existing = aModality(ModalityStatus.ACTIVE);
            when(repository.findById(1L)).thenReturn(Optional.of(existing));

            Modality result = service.update(1L, Modality.builder().name("  Basketball ").build());

            assertThat(result).isSameAs(existing);
            assertThat(result.getName()).isEqualTo("Basketball");
            verify(repository).flush();
            verify(repository, never()).save(any(Modality.class));
        }

        @Test
        @DisplayName("should throw ModalityAlreadyExistsException when updating to duplicate name")
        void shouldThrowWhenUpdatingToDuplicateName() {
            Modality existing = aModality(ModalityStatus.ACTIVE);
            when(repository.findById(1L)).thenReturn(Optional.of(existing));
            when(repository.existsByNameIgnoreCaseAndIdNot("Basketball", 1L)).thenReturn(true);

            assertThatThrownBy(() -> service.update(1L, Modality.builder().name("Basketball").build()))
                    .isInstanceOf(ModalityAlreadyExistsException.class)
                    .hasMessage("Modality with this name already exists");
        }

        @Test
        @DisplayName("should translate concurrent unique constraint violation on update")
        void shouldTranslateConstraintViolationOnUpdate() {
            Modality existing = aModality(ModalityStatus.ACTIVE);
            when(repository.findById(1L)).thenReturn(Optional.of(existing));
            when(repository.existsByNameIgnoreCaseAndIdNot("Basketball", 1L)).thenReturn(false);
            doThrow(new DataIntegrityViolationException("Duplicate",
                    new RuntimeException("Duplicate entry 'Basketball' for key 'uk_db_modality_name'")))
                    .when(repository).flush();

            assertThatThrownBy(() -> service.update(1L, Modality.builder().name("Basketball").build()))
                    .isInstanceOf(ModalityAlreadyExistsException.class)
                    .hasMessage("Modality with this name already exists");
        }

        @Test
        @DisplayName("should throw InactiveModalityException when the modality is INACTIVE")
        void shouldThrowInactiveWhenUpdatingInactive() {
            Modality existing = aModality(ModalityStatus.INACTIVE);
            when(repository.findById(1L)).thenReturn(Optional.of(existing));

            assertThatThrownBy(() -> service.update(1L, Modality.builder().name("Basketball").build()))
                    .isInstanceOf(InactiveModalityException.class)
                    .hasMessage("Modality is inactive; reactivate it before editing");
        }

        @Test
        @DisplayName("should throw ModalityNotFoundException when the id does not exist")
        void shouldThrowNotFoundWhenUpdatingNonexistentId() {
            assertThatThrownBy(() -> service.update(1L, Modality.builder().name("Basketball").build()))
                    .isInstanceOf(ModalityNotFoundException.class)
                    .hasMessage("Modality not found");
        }
    }

    @Nested
    @DisplayName("business rules")
    class BusinessRules {

        @Test
        @DisplayName("should not deactivate a modality with an active team")
        void shouldNotDeactivateWithActiveTeam() {
            Modality modality = Modality.builder().id(1L).status(ModalityStatus.ACTIVE).build();
            when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(modality));
            when(teamRepository.existsByModalityIdAndStatus(1L, TeamStatus.ACTIVE)).thenReturn(true);

            assertThatThrownBy(() -> service.deactivate(1L))
                    .isInstanceOf(ActiveReferenceException.class);
        }

        @Test
        @DisplayName("should not deactivate a modality with a non-canceled competition ending on or after today")
        void shouldNotDeactivateWithActiveCompetition() {
            Modality modality = Modality.builder().id(1L).status(ModalityStatus.ACTIVE).build();
            when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(modality));
            when(teamRepository.existsByModalityIdAndStatus(1L, TeamStatus.ACTIVE)).thenReturn(false);
            when(competitionRepository.existsByModalityIdAndStatusNotAndEndDateGreaterThanEqual(
                    1L, CompetitionStatus.CANCELED, TODAY)).thenReturn(true);

            assertThatThrownBy(() -> service.deactivate(1L))
                    .isInstanceOf(ActiveReferenceException.class);
        }

        @Test
        @DisplayName("should deactivate when remaining non-canceled competitions already ended before today")
        void shouldDeactivateWhenCompetitionsEndedBeforeToday() {
            Modality modality = Modality.builder().id(1L).status(ModalityStatus.ACTIVE).build();
            when(repository.findByIdForUpdate(1L)).thenReturn(Optional.of(modality));
            when(teamRepository.existsByModalityIdAndStatus(1L, TeamStatus.ACTIVE)).thenReturn(false);
            when(competitionRepository.existsByModalityIdAndStatusNotAndEndDateGreaterThanEqual(
                    1L, CompetitionStatus.CANCELED, TODAY)).thenReturn(false);

            Modality result = service.deactivate(1L);

            assertThat(result.getStatus()).isEqualTo(ModalityStatus.INACTIVE);
        }
    }
}
