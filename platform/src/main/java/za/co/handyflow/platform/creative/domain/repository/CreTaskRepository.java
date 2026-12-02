package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreTask;

import java.util.List;
import java.util.UUID;

public interface CreTaskRepository extends JpaRepository<CreTask, UUID> {
    List<CreTask> findByJobIdOrderBySortOrderAscCreatedAtAsc(UUID jobId);

    /** Tasks not done, on jobs still being worked (not delivered, invoiced, cancelled or deleted). */
    @org.springframework.data.jpa.repository.Query("""
        SELECT t FROM CreTask t
        WHERE t.tenantId = :tenantId AND t.status <> 'DONE'
        AND t.jobId IN (SELECT j.id FROM CreJob j WHERE j.tenantId = :tenantId AND j.deletedAt IS NULL
                        AND j.status NOT IN ('DELIVERED','INVOICED','CANCELLED'))
        """)
    List<CreTask> findOpenForCapacity(za.co.handyflow.platform.shared.TenantId tenantId, org.springframework.data.domain.Pageable page);
}
