package br.gov.quixada.sports.stage;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StageGroupTeamRepository extends JpaRepository<StageGroupTeam, Long> {

    @EntityGraph(attributePaths = {"group", "teamRegistration", "teamRegistration.team"})
    List<StageGroupTeam> findByStageIdOrderByGroupGroupOrderAscIdAsc(Long stageId);

    @EntityGraph(attributePaths = {"teamRegistration", "teamRegistration.team"})
    List<StageGroupTeam> findByGroupIdOrderByIdAsc(Long groupId);

    void deleteByStageId(Long stageId);
}
