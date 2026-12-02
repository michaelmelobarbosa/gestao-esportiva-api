package br.gov.quixada.sports.athlete;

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
public interface AthleteRepository extends JpaRepository<Athlete, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Athlete a where a.id = :id")
    Optional<Athlete> findByIdForUpdate(@Param("id") Long id);

    Optional<Athlete> findByCpf(String cpf);

    boolean existsByCpf(String cpf);

    Page<Athlete> findByNormalizedFullNameStartingWith(String normalizedFullName, Pageable pageable);

    Page<Athlete> findByStatus(AthleteStatus status, Pageable pageable);

    Page<Athlete> findByNormalizedFullNameStartingWithAndStatus(String normalizedFullName,
                                                                    AthleteStatus status, Pageable pageable);
}
