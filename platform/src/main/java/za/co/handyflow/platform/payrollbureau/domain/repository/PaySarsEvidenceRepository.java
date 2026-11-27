package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PaySarsEvidence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaySarsEvidenceRepository extends JpaRepository<PaySarsEvidence, UUID> {

    @Query("SELECT e FROM PaySarsEvidence e WHERE e.tenantId = :tenantId AND e.deadlineId = :deadlineId")
    Optional<PaySarsEvidence> findByDeadline(@Param("tenantId") UUID tenantId, @Param("deadlineId") UUID deadlineId);

    @Query("SELECT e FROM PaySarsEvidence e WHERE e.tenantId = :tenantId AND e.deadlineId IN :ids")
    List<PaySarsEvidence> findByDeadlines(@Param("tenantId") UUID tenantId, @Param("ids") List<UUID> ids);
}
