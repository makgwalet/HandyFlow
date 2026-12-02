package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreScopeChange;

import java.util.List;
import java.util.UUID;

public interface CreScopeChangeRepository extends JpaRepository<CreScopeChange, UUID> {
    /** Per job: [jobId, total of approved scope changes]. */
    @org.springframework.data.jpa.repository.Query("""
        SELECT s.jobId, SUM(s.extraAmount) FROM CreScopeChange s
        WHERE s.tenantId = :tenantId AND s.status = 'APPROVED'
        GROUP BY s.jobId
        """)
    List<Object[]> approvedByJob(za.co.handyflow.platform.shared.TenantId tenantId);

    long countByTenantIdAndStatus(za.co.handyflow.platform.shared.TenantId tenantId, String status);

    List<CreScopeChange> findByJobIdOrderByCreatedAtDesc(UUID jobId);
}
