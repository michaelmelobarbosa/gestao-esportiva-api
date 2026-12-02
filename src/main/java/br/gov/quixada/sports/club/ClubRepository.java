package br.gov.quixada.sports.club;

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
public interface ClubRepository extends JpaRepository<Club, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Club c where c.id = :id")
    Optional<Club> findByIdForUpdate(@Param("id") Long id);

    Page<Club> findByNameContainingIgnoreCase(String name, Pageable pageable);

    Page<Club> findByStatus(ClubStatus status, Pageable pageable);

    Page<Club> findByNameContainingIgnoreCaseAndStatus(String name, ClubStatus status, Pageable pageable);
}
