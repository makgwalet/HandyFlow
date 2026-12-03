package za.co.handyflow.platform.recruitmentagency.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyTimesheet;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecAgencyTimesheetRepository extends JpaRepository<RecAgencyTimesheet, UUID> {

    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.assignmentId = :assignmentId ORDER BY t.weekStart DESC")
    List<RecAgencyTimesheet> findForAssignment(@Param("tenantId") UUID tenantId, @Param("assignmentId") UUID assignmentId);

    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.assignmentId = :assignmentId AND t.weekStart = :weekStart")
    Optional<RecAgencyTimesheet> findByWeek(@Param("tenantId") UUID tenantId, @Param("assignmentId") UUID assignmentId, @Param("weekStart") LocalDate weekStart);

    /** Approved weeks not yet invoiced, locked so two people invoicing the same client together are handled one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.assignmentId IN :assignmentIds AND t.status = 'APPROVED' AND t.invoiceId IS NULL AND t.weekStart <= :through ORDER BY t.weekStart, t.assignmentId")
    List<RecAgencyTimesheet> findUninvoicedForUpdate(@Param("tenantId") UUID tenantId, @Param("assignmentIds") java.util.Collection<UUID> assignmentIds, @Param("through") LocalDate through);

    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.status = :status ORDER BY t.weekStart, t.submittedAt")
    List<RecAgencyTimesheet> findByStatus(@Param("tenantId") UUID tenantId, @Param("status") String status);

    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.invoiceId = :invoiceId ORDER BY t.weekStart, t.assignmentId")
    List<RecAgencyTimesheet> findForInvoice(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);

    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.invoiceId IS NOT NULL ORDER BY t.weekStart DESC")
    List<RecAgencyTimesheet> findInvoiced(@Param("tenantId") UUID tenantId);

    @Query("SELECT t FROM RecAgencyTimesheet t WHERE t.tenantId = :tenantId AND t.status = 'APPROVED' AND t.weekStart >= :from AND t.weekStart <= :to ORDER BY t.weekStart, t.assignmentId")
    List<RecAgencyTimesheet> findApprovedBetween(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to);
}
