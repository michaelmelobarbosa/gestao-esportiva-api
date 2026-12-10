package br.gov.quixada.sports.stage;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StageGroupRepository extends JpaRepository<StageGroup, Long> {

    List<StageGroup> findByStageIdOrderByGroupOrderAsc(Long stageId);
}
