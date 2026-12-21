package za.co.handyflow.platform.hr.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.hr.domain.model.HrPayRun;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HrPayRunRepository extends JpaRepository<HrPayRun, UUID> {

    @Query("SELECT r FROM HrPayRun r WHERE r.tenantId = :#{#tenantId.value} ORDER BY r.periodStart DESC")
    Page<HrPayRun> findAllByTenant(TenantId tenantId, Pageable pageable);

    @Query("SELECT r FROM HrPayRun r WHERE r.tenantId = :#{#tenantId.value} AND r.id = :id")
    Optional<HrPayRun> findByTenantAndId(TenantId tenantId, UUID id);

    @Query("SELECT COUNT(r) FROM HrPayRun r WHERE r.tenantId = :#{#tenantId.value}")
    long countByTenant(TenantId tenantId);

    /** The most recent earlier run that was approved, finalised or issued before approval existed. Used to compare. */
    @Query("""
            SELECT r FROM HrPayRun r WHERE r.tenantId = :#{#tenantId.value} AND r.periodStart < :before
              AND r.status IN ('APPROVED', 'FINALISED', 'COMPLETED') ORDER BY r.periodStart DESC""")
    List<HrPayRun> previousIssued(TenantId tenantId, LocalDate before, Pageable page);

    /** Runs paid inside the window, whatever their status (cancelled ones are left out by the caller). */
    @Query("SELECT r FROM HrPayRun r WHERE r.tenantId = :#{#tenantId.value} AND r.payDate BETWEEN :from AND :to ORDER BY r.payDate")
    List<HrPayRun> paidBetween(TenantId tenantId, LocalDate from, LocalDate to);

    @Query("SELECT r FROM HrPayRun r WHERE r.tenantId = :#{#tenantId.value} ORDER BY r.payDate, r.payRunNumber")
    List<HrPayRun> findEveryRun(TenantId tenantId);

    /** Runs, other than cancelled ones, whose period shares a day with the given one. */
    @Query("""
            SELECT COUNT(r) FROM HrPayRun r WHERE r.tenantId = :#{#tenantId.value} AND r.status <> 'CANCELLED'
              AND r.periodStart <= :periodEnd AND r.periodEnd >= :periodStart""")
    long countOverlapping(TenantId tenantId, LocalDate periodStart, LocalDate periodEnd);
}
