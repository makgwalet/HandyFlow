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

    /** Per person: [userId, hours] logged with a work date in [from, to). */
    @org.springframework.data.jpa.repository.Query("""
        SELECT t.userId, SUM(t.hours) FROM CreTimeEntry t
        WHERE t.tenantId = :tenantId AND t.workDate >= :from AND t.workDate < :to
        GROUP BY t.userId
        """)
    List<Object[]> hoursByUser(za.co.handyflow.platform.shared.TenantId tenantId, java.time.LocalDate from, java.time.LocalDate to);

    /** Hours logged on the retainer's jobs with a work date in [from, to). */
    @org.springframework.data.jpa.repository.Query("""
        SELECT COALESCE(SUM(t.hours), 0) FROM CreTimeEntry t
        WHERE t.tenantId = :tenantId
        AND t.workDate >= :from AND t.workDate < :to
        AND t.jobId IN (SELECT j.id FROM CreJob j WHERE j.tenantId = :tenantId AND j.retainerId = :retainerId)
        """)
    java.math.BigDecimal hoursForRetainer(za.co.handyflow.platform.shared.TenantId tenantId, UUID retainerId, java.time.LocalDate from, java.time.LocalDate to);

    List<CreTimeEntry> findByJobIdOrderByWorkDateDescCreatedAtDesc(UUID jobId);
}
