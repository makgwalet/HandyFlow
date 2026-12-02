package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCvAccessLog;

import java.util.List;
import java.util.UUID;

public interface RecAgencyCvAccessLogRepository extends JpaRepository<RecAgencyCvAccessLog, UUID> {

    @Query("SELECT l FROM RecAgencyCvAccessLog l WHERE l.tenantId = :tenantId AND l.candidateId = :candidateId ORDER BY l.createdAt DESC")
    List<RecAgencyCvAccessLog> findForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);
}
