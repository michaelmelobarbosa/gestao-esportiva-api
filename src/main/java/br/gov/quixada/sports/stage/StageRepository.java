package br.gov.quixada.sports.stage;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface StageRepository extends JpaRepository<Stage, Long> {

    @EntityGraph(attributePaths = {"category", "category.competition"})
    List<Stage> findByCategoryIdAndStatusNotOrderByStageOrderAsc(Long categoryId, StageStatus canceled);

    @EntityGraph(attributePaths = {"category", "category.competition"})
    Optional<Stage> findByCategoryIdAndStageOrderAndStatusNot(Long categoryId, Integer stageOrder, StageStatus canceled);

    boolean existsByCategoryIdAndStatusNot(Long categoryId, StageStatus canceled);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Stage s left join fetch s.category c left join fetch c.competition where s.id = :id")
    Optional<Stage> findByIdForUpdate(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = {"category", "category.competition"})
    Optional<Stage> findById(Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Stage s
            set s.status = :canceled, s.canceledAt = :canceledAt
            where s.category.competition.id = :competitionId
              and s.status in :statuses
            """)
    int cancelByCompetition(@Param("competitionId") Long competitionId,
                            @Param("statuses") Collection<StageStatus> statuses,
                            @Param("canceled") StageStatus canceled,
                            @Param("canceledAt") LocalDateTime canceledAt);
}
