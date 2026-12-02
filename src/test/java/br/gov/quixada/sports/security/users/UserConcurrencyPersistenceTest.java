package br.gov.quixada.sports.security.users;

import br.gov.quixada.sports.modality.Modality;
import br.gov.quixada.sports.modality.ModalityRepository;
import br.gov.quixada.sports.modality.ModalityStatus;
import br.gov.quixada.sports.security.auth.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@DisplayName("User optimistic locking & Modality uniqueness — JPA persistence")
class UserConcurrencyPersistenceTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ModalityRepository modalityRepository;

    @Test
    @DisplayName("incrementTokenVersionById updates versions atomically and triggers optimistic lock on stale entity")
    void atomicTokenVersionIncrementPreventsStaleOverwrite() {
        User saved = entityManager.persistFlushFind(
                new User("john", "john.lock@quixada.gov.br", "encoded-hash", UserRole.ADMIN));
        Long userId = saved.getId();
        entityManager.detach(saved);

        int updatedRows = userRepository.incrementTokenVersionById(userId);
        assertThat(updatedRows).isEqualTo(1);

        User reloaded = userRepository.findById(userId).orElseThrow();
        assertThat(reloaded.getTokenVersion()).isEqualTo(1);
        assertThat(reloaded.getVersion()).isEqualTo(1L);
        assertThat(reloaded.getPassword()).isEqualTo("encoded-hash");
        assertThat(reloaded.getRole()).isEqualTo(UserRole.ADMIN);

        saved.setUsername("stale-overwrite");
        assertThatThrownBy(() -> {
            userRepository.saveAndFlush(saved);
        }).isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    @DisplayName("ModalityRepository enforces unique modality name and case-insensitive existence check")
    void modalityUniqueNameIsEnforcedAtDbLevel() {
        modalityRepository.saveAndFlush(Modality.builder().name("Futsal").status(ModalityStatus.ACTIVE).build());

        assertThat(modalityRepository.existsByNameIgnoreCase("futsal")).isTrue();
        assertThat(modalityRepository.existsByNameIgnoreCase("Volleyball")).isFalse();

        Modality duplicate = Modality.builder().name("Futsal").status(ModalityStatus.ACTIVE).build();
        assertThatThrownBy(() -> modalityRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
