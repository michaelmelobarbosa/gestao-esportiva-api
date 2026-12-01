package br.gov.quixada.sports.modality;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ModalityRepository extends JpaRepository<Modality, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Modality m where m.id = :id")
    Optional<Modality> findByIdForUpdate(@Param("id") Long id);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    Page<Modality> findByNameContainingIgnoreCase(String name, Pageable pageable);

    Page<Modality> findByStatus(ModalityStatus status, Pageable pageable);

    Page<Modality> findByNameContainingIgnoreCaseAndStatus(String name, ModalityStatus status, Pageable pageable);
}
