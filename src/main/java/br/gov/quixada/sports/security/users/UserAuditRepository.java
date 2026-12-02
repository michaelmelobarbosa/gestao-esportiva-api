package br.gov.quixada.sports.security.users;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface UserAuditRepository extends JpaRepository<UserAudit, Long>, JpaSpecificationExecutor<UserAudit> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from UserAudit a where a.occurredAt < :cutoff")
    int deleteByOccurredAtBefore(@Param("cutoff") LocalDateTime cutoff);
}
