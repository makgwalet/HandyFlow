package za.co.handyflow.platform.invoicing.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    @Query("""
        SELECT i FROM Invoice i
        WHERE i.tenantId = :tenantId
        AND i.deletedAt IS NULL
        ORDER BY i.createdAt DESC
        """)
    Page<Invoice> findAllActive(TenantId tenantId, Pageable pageable);

    @Query("""
        SELECT i FROM Invoice i
        LEFT JOIN FETCH i.lineItems
        WHERE i.tenantId = :tenantId
        AND i.id = :id
        AND i.deletedAt IS NULL
        """)
    Optional<Invoice> findActiveByIdWithLineItems(TenantId tenantId, UUID id);

    /** Only the numbers: rows of [id, invoice number]. Never with an empty collection; {@link #numbersOf} sees to that. */
    @Query("SELECT i.id, i.invoiceNumber FROM Invoice i WHERE i.tenantId = :tenantId AND i.id IN :ids AND i.deletedAt IS NULL")
    List<Object[]> findNumbers(TenantId tenantId, Collection<UUID> ids);

    /** The numbers of these invoices together, for a list that shows nothing else of them. */
    default Map<UUID, String> numbersOf(TenantId tenantId, Collection<UUID> ids) {
        Map<UUID, String> m = new HashMap<>();
        if (!ids.isEmpty()) for (Object[] r : findNumbers(tenantId, ids)) m.put((UUID) r[0], (String) r[1]);
        return m;
    }

    /** Finance patch F8: a customer's invoices that still owe something, oldest due first. */
    @Query("""
        SELECT i FROM Invoice i
        WHERE i.tenantId = :tenantId
        AND i.customerId = :customerId
        AND i.deletedAt IS NULL
        AND i.status IN (za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus.ISSUED,
                         za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus.PARTIALLY_PAID,
                         za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus.OVERDUE)
        ORDER BY i.dueDate ASC NULLS LAST, i.issuedAt ASC
        """)
    List<Invoice> findOpenForCustomer(TenantId tenantId, UUID customerId);

    // JPQL with SpEL — TenantId works here via :#{#tenantId.value} unwrapping
    @Query("SELECT COUNT(i) FROM Invoice i WHERE i.tenantId.value = :#{#tenantId.value} AND i.deletedAt IS NULL")
    long countAllByTenantId(TenantId tenantId);

    /**
     * FIX: "no statement of account PDF" gap — no existing query filtered
     * invoices by customer at all. Deliberately no lineItems JOIN FETCH: a
     * statement shows per-invoice totals, not line-item detail, so this
     * avoids pulling data the statement never renders.
     */
    @Query("""
        SELECT i FROM Invoice i
        WHERE i.tenantId = :tenantId
        AND i.customerId = :customerId
        AND i.deletedAt IS NULL
        ORDER BY i.createdAt DESC
        """)
    List<Invoice> findByCustomer(TenantId tenantId, UUID customerId);

    // WHY CAST(:tenantId AS uuid)?
    // Neither :tenantId::uuid (named param) nor ?1::uuid (positional param) work in
    // Hibernate 6 native queries — the :: suffix is parsed as part of the parameter label.
    // CAST(:tenantId AS uuid) is ANSI SQL that PostgreSQL supports and Hibernate parses
    // the parameter as just :tenantId (a plain string), then wraps it in a SQL CAST at
    // the DB level — no colon collision, no label parsing issue.
    @Query(value = """
        SELECT * FROM invoices
        WHERE tenant_id = CAST(:tenantId AS uuid)
        AND deleted_at IS NULL
        AND status IN ('ISSUED', 'PARTIALLY_PAID', 'PAID', 'OVERPAID', 'OVERDUE')
        AND (
            (issued_at IS NOT NULL AND issued_at::date >= :from AND issued_at::date <= :to)
            OR
            (issued_at IS NULL AND created_at::date >= :from AND created_at::date <= :to)
        )
        ORDER BY created_at DESC
        """, nativeQuery = true)
    List<Invoice> findAllForVat(
            @Param("tenantId") String tenantId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    @Query(value = """
        SELECT * FROM invoices
        WHERE tenant_id = CAST(:tenantId AS uuid)
        AND deleted_at IS NULL
        AND status IN ('ISSUED', 'PARTIALLY_PAID', 'OVERDUE')
        ORDER BY due_date ASC NULLS LAST
        """, nativeQuery = true)
    List<Invoice> findOutstandingForTenant(@Param("tenantId") String tenantId);

    // Cross-tenant by design — same pattern as QuoteRepository.findExpiredQuotes
    // and RecurringScheduleRepository.findDueSchedules. This is a nightly
    // batch job's query, not a tenant-scoped read, so no tenantId filter.
    @Query("""
        SELECT i FROM Invoice i
        WHERE i.status IN (za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus.ISSUED,
                            za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus.PARTIALLY_PAID,
                            za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus.OVERDUE)
        AND i.dueDate IS NOT NULL
        AND i.dueDate < :today
        AND i.deletedAt IS NULL
        """)
    List<Invoice> findOverdueInvoices(@Param("today") LocalDate today);

    // Read-only sale lines for other modules (InvoicingFacade): the invoices that contain these line items.
    @Query("""
        SELECT DISTINCT i FROM Invoice i
        JOIN i.lineItems li
        WHERE i.tenantId = :tenantId
        AND i.deletedAt IS NULL
        AND li.id IN :lineIds
        """)
    List<Invoice> findByLineItemIds(TenantId tenantId, Collection<UUID> lineIds);

    // Invoices issued in [fromInstant, toInstant) with one of the given statuses, newest first.
    @Query("""
        SELECT i FROM Invoice i
        WHERE i.tenantId = :tenantId
        AND i.deletedAt IS NULL
        AND i.status IN :statuses
        AND i.issuedAt >= :fromInstant
        AND i.issuedAt < :toInstant
        ORDER BY i.issuedAt DESC
        """)
    List<Invoice> findIssuedBetween(TenantId tenantId, Collection<InvoiceStatus> statuses, Instant fromInstant, Instant toInstant, Pageable pageable);
}
