package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreJobCost;

import java.util.List;
import java.util.UUID;

public interface CreJobCostRepository extends JpaRepository<CreJobCost, UUID> {
    /** Per job: [jobId, total of other costs]. */
    @org.springframework.data.jpa.repository.Query("""
        SELECT c.jobId, SUM(c.amount) FROM CreJobCost c
        WHERE c.tenantId = :tenantId
        GROUP BY c.jobId
        """)
    List<Object[]> sumsByJob(za.co.handyflow.platform.shared.TenantId tenantId);

    List<CreJobCost> findByJobIdOrderByCostDateDescCreatedAtDesc(UUID jobId);
}
