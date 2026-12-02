package za.co.handyflow.platform.recruitmentagency.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidateMessage;

import java.util.List;
import java.util.UUID;

public interface RecAgencyCandidateMessageRepository extends JpaRepository<RecAgencyCandidateMessage, UUID> {

    @Query("SELECT m FROM RecAgencyCandidateMessage m WHERE m.tenantId = :tenantId AND m.candidateId = :candidateId ORDER BY m.occurredAt DESC")
    List<RecAgencyCandidateMessage> findForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);

    @Modifying
    @Query("DELETE FROM RecAgencyCandidateMessage m WHERE m.tenantId = :tenantId AND m.candidateId = :candidateId")
    int deleteForCandidate(@Param("tenantId") UUID tenantId, @Param("candidateId") UUID candidateId);
}
