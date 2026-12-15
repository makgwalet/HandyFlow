package za.co.handyflow.platform.bookingagency.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyInvoice;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface BookAgencyInvoiceRepository extends JpaRepository<BookAgencyInvoice, UUID> {

    @Query("SELECT i FROM BookAgencyInvoice i WHERE i.clientId = :clientId ORDER BY i.periodStart DESC")
    Page<BookAgencyInvoice> findByClient(@Param("clientId") UUID clientId, Pageable pageable);

    /** What a client may see: invoices that have been sent to them (not drafts). */
    @Query("SELECT i FROM BookAgencyInvoice i WHERE i.clientId = :clientId AND i.status <> 'DRAFT' AND NOT (i.status = 'VOID' AND i.sentAt IS NULL) ORDER BY i.periodStart DESC")
    java.util.List<BookAgencyInvoice> findIssuedByClient(@Param("clientId") UUID clientId);

    @Query("SELECT i FROM BookAgencyInvoice i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<BookAgencyInvoice> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Same, with the row locked until the transaction ends, so two requests cannot change one invoice at the same time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM BookAgencyInvoice i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<BookAgencyInvoice> findByTenantAndIdForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Sent invoices that still have a balance, oldest due date first. */
    @Query("SELECT i FROM BookAgencyInvoice i WHERE i.clientId = :clientId AND i.status IN ('SENT','PARTIAL','OVERDUE') AND i.total > i.amountPaid + i.creditedAmount + i.creditMoved ORDER BY i.dueDate, i.invoiceNumber")
    java.util.List<BookAgencyInvoice> findOpenByClient(@Param("clientId") UUID clientId);

    /** Invoices holding credit on the client's account (paid or credited beyond their total), oldest first. */
    @Query("SELECT i FROM BookAgencyInvoice i WHERE i.clientId = :clientId AND i.status NOT IN ('DRAFT','VOID') AND i.total < i.amountPaid + i.creditedAmount + i.creditMoved ORDER BY i.invoiceDate, i.invoiceNumber")
    java.util.List<BookAgencyInvoice> findHoldingCredit(@Param("clientId") UUID clientId);

    boolean existsByClientIdAndPeriodStart(UUID clientId, LocalDate periodStart);

    /** Unpaid invoices past their due date that have had fewer than the most reminders, across all tenants. ReminderRules decides the rest. */
    @Query("SELECT i FROM BookAgencyInvoice i WHERE i.status IN ('SENT','PARTIAL','OVERDUE') AND i.total > i.amountPaid + i.creditedAmount + i.creditMoved AND i.dueDate < :today AND i.reminderCount < :max ORDER BY i.dueDate")
    java.util.List<BookAgencyInvoice> findReminderCandidates(@Param("today") java.time.LocalDate today, @Param("max") int max);

    /** Takes the next reminder for this invoice. Returns 1 for the one caller whose count was still current, 0 for anyone else. */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE BookAgencyInvoice i SET i.lastReminderAt = :now, i.reminderCount = i.reminderCount + 1 WHERE i.id = :id AND i.reminderCount = :expected")
    int claimReminder(@Param("id") UUID id, @Param("expected") int expected, @Param("now") java.time.Instant now);
}
