package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.creative.domain.model.CreFreelancerEntry;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface CreFreelancerEntryRepository extends JpaRepository<CreFreelancerEntry, UUID> {
    List<CreFreelancerEntry> findByJobIdOrderByWorkDateDescCreatedAtDesc(UUID jobId);

    List<CreFreelancerEntry> findByFreelancerId(UUID freelancerId);

    boolean existsByFreelancerId(UUID freelancerId);

    /** Rand cost of a job's approved freelancer entries, at the rate and exchange rate fixed when each was approved. */
    @Query("""
        SELECT COALESCE(SUM(e.units * e.approvedRate * e.approvedFx), 0) FROM CreFreelancerEntry e
        WHERE e.tenantId = :tenantId AND e.jobId = :jobId AND e.approved = true
        """)
    BigDecimal approvedCost(TenantId tenantId, UUID jobId);

    /** Per job: [jobId, rand cost of approved entries]. */
    @Query("""
        SELECT e.jobId, SUM(e.units * e.approvedRate * e.approvedFx) FROM CreFreelancerEntry e
        WHERE e.tenantId = :tenantId AND e.approved = true
        GROUP BY e.jobId
        """)
    List<Object[]> approvedCostByJob(TenantId tenantId);
}
