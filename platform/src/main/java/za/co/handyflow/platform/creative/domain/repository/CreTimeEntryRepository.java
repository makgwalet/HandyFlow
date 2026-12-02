package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreTimeEntry;

import java.util.List;
import java.util.UUID;

public interface CreTimeEntryRepository extends JpaRepository<CreTimeEntry, UUID> {
    /** Per job: [jobId, hours, cost of rated hours, hours with no rate]. */
    @org.springframework.data.jpa.repository.Query("""
        SELECT t.jobId, SUM(t.hours),
               SUM(CASE WHEN t.hourlyRate IS NOT NULL THEN t.hours * t.hourlyRate ELSE 0 END),
               SUM(CASE WHEN t.hourlyRate IS NULL THEN t.hours ELSE 0 END)
        FROM CreTimeEntry t
        WHERE t.tenantId = :tenantId
        GROUP BY t.jobId
        """)
    List<Object[]> sumsByJob(za.co.handyflow.platform.shared.TenantId tenantId);

    List<CreTimeEntry> findByJobIdOrderByWorkDateDescCreatedAtDesc(UUID jobId);
}
