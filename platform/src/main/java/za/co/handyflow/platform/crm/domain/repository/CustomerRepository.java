package za.co.handyflow.platform.crm.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.crm.domain.model.CustomerStatus;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * CustomerRepository — Spring Data JPA interface.
 *
 * DESIGN PRINCIPLES:
 *
 * 1. ALL queries filter by tenant_id.
 *    There is no query that can return data from another tenant.
 *    Multi-tenancy is enforced at the repository layer, not just
 *    at the service layer.  Defence in depth.
 *
 * 2. Soft-delete is invisible.
 *    "Active" queries always include WHERE deleted_at IS NULL.
 *    The only methods that can see deleted records are explicitly
 *    named "findDeleted..." so it's impossible to accidentally
 *    return deleted data in a normal list query.
 *
 * 3. Full-text search uses the GIN index from V8.
 *    The old ILIKE '%term%' does a full table scan.
 *    searchActive() now uses Postgres tsvector (see V8 migration)
 *    which is O(log N) instead of O(N) — critical at scale.
 *
 * 4. existsByEmail uses a partial index-friendly query.
 *    We exclude the current customer's ID on update checks so the
 *    query correctly handles "email unchanged on update" without a
 *    false positive.
 */
public interface CustomerRepository extends JpaRepository<Customer, UUID>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<Customer> {

    // ── Active queries (deleted_at IS NULL) ──────────────────────────────────

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
            ORDER BY c.name ASC
            """)
    Page<Customer> findAllActive(@Param("tenantId") TenantId tenantId, Pageable pageable);

    /** The same list, ordered only by the Pageable's sort (the list screen's sort choice). */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
            """)
    Page<Customer> findAllActiveSorted(@Param("tenantId") TenantId tenantId, Pageable pageable);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND c.id = :id
            """)
    Optional<Customer> findActiveById(@Param("tenantId") TenantId tenantId,
                                      @Param("id") UUID id);


    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name))
            ORDER BY c.createdAt ASC
            """)
    List<Customer> findActiveByExactName(@Param("tenantId") TenantId tenantId, @Param("name") String name);

    /** Type-ahead: name, email or phone starting with the text. The caller has already removed LIKE wildcards from it. */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND (LOWER(c.name) LIKE CONCAT(LOWER(:text), '%')
                   OR LOWER(c.email) LIKE CONCAT(LOWER(:text), '%')
                   OR c.phone LIKE CONCAT(:text, '%'))
            ORDER BY c.name ASC
            """)
    List<Customer> searchActive(@Param("tenantId") TenantId tenantId, @Param("text") String text,
                                org.springframework.data.domain.Pageable page);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND c.email IS NOT NULL
              AND LOWER(TRIM(c.email)) = LOWER(TRIM(:email))
            ORDER BY c.createdAt ASC
            """)
    List<Customer> findAllActiveByEmail(@Param("tenantId") TenantId tenantId, @Param("email") String email);

    /**
     * FIX: backlog 4.3 — backs the funnel/conversion-rate report.
     * CrmReportingService needs every active lead's id and createdAt
     * (createdAt doubles as each lead's implicit "entered NEW" timestamp
     * — see that class's own Javadoc for why NEW itself is never a
     * logged activity).
     * <p>
     * Filtering on customerType = LEAD is deliberately the only filter —
     * confirmed directly against the complete Customer.java (read in
     * full this session) that no method anywhere converts customerType
     * from LEAD to CUSTOMER automatically; changeStage() only ever
     * updates pipelineStage. That means a WON or LOST lead is still
     * customerType=LEAD, so this query correctly keeps including them —
     * they're exactly the leads whose full journey, including its
     * terminal stage, the report needs to count. If a real
     * lead-to-customer conversion method gets added later, this query's
     * behavior (and the report's totals) would need revisiting.
     */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND (c.customerType = za.co.handyflow.platform.crm.domain.model.CustomerType.LEAD
                   OR c.pipelineStage IS NOT NULL)
            """)
    List<Customer> findAllActiveLeads(@Param("tenantId") TenantId tenantId);

    /** Leads still being worked (no stage yet, new, contacted or qualified), newest first. The caller passes the cap as a page size. */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND (c.customerType = za.co.handyflow.platform.crm.domain.model.CustomerType.LEAD OR c.pipelineStage IS NOT NULL)
              AND (c.pipelineStage IS NULL OR c.pipelineStage NOT IN (za.co.handyflow.platform.crm.domain.model.LeadStage.WON, za.co.handyflow.platform.crm.domain.model.LeadStage.LOST))
            ORDER BY c.createdAt DESC, c.id
            """)
    List<Customer> findOpenLeads(@Param("tenantId") TenantId tenantId, Pageable pageable);

    /** Leads closed as the given stage (WON or LOST) and touched since the cutoff, most recently touched first. */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND c.pipelineStage = :stage
              AND c.updatedAt >= :since
            ORDER BY c.updatedAt DESC, c.id
            """)
    List<Customer> findClosedLeads(@Param("tenantId") TenantId tenantId,
                                   @Param("stage") za.co.handyflow.platform.crm.domain.model.LeadStage stage,
                                   @Param("since") Instant since, Pageable pageable);

    /**
     * FIX: backlog 4.1 — "no lead ownership/assignment" gap. Backs the
     * "my leads" filter on the customer list endpoint: shows records this
     * user owns, plus any that are still unowned — an unowned lead must
     * stay visible to everyone, not disappear once ownership exists as a
     * concept, or leads nobody has claimed yet would silently vanish from
     * every filtered view.
     */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND (c.ownerId = :ownerId OR c.ownerId IS NULL)
            ORDER BY c.name ASC
            """)
    Page<Customer> findAllActiveForOwnerOrUnassigned(@Param("tenantId") TenantId tenantId,
                                                     @Param("ownerId") UUID ownerId,
                                                     Pageable pageable);

    /**
     * The list with narrowing choices. Each choice has an "any" flag and a stand-in value so no parameter is ever null
     * (an untyped null enum or UUID parameter is rejected by Postgres). {@code term} is a LIKE pattern from
     * {@code CustomerFilter.containsPattern} (backslash escapes), matched on name, email and phone. Written as lower(name), lower(email) and phone
     * on purpose: those are the expressions the trigram indexes in V1022 are built on.
     */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND (:anyType = true OR c.customerType = :type)
              AND (:anyStatus = true OR c.status = :status)
              AND (:anyOwner = true OR c.ownerId = :ownerId)
              AND (:unowned = false OR c.ownerId IS NULL)
              AND (:anySource = true OR c.leadSource = :source)
              AND (:anyTag = true OR :tag MEMBER OF c.tags)
              AND (:anyTerm = true OR LOWER(c.name) LIKE :term ESCAPE '\\'
                   OR LOWER(c.email) LIKE :term ESCAPE '\\'
                   OR c.phone LIKE :term ESCAPE '\\')
            """)
    Page<Customer> findFiltered(@Param("tenantId") TenantId tenantId,
                                @Param("anyType") boolean anyType, @Param("type") za.co.handyflow.platform.crm.domain.model.CustomerType type,
                                @Param("anyStatus") boolean anyStatus, @Param("status") za.co.handyflow.platform.crm.domain.model.CustomerStatus status,
                                @Param("anyOwner") boolean anyOwner, @Param("ownerId") UUID ownerId,
                                @Param("unowned") boolean unowned,
                                @Param("anySource") boolean anySource, @Param("source") za.co.handyflow.platform.crm.domain.model.LeadSource source,
                                @Param("anyTag") boolean anyTag, @Param("tag") String tag,
                                @Param("anyTerm") boolean anyTerm, @Param("term") String term,
                                Pageable pageable);

    /**
     * NEW: backs CrmFacade.findActiveCustomersWithEmail() — added for the
     * Marketing module's contact sync, which previously had no facade
     * method for enumerating the customer base at all and was reading
     * `customers` directly via raw SQL instead.
     * <p>
     * Deliberately does NOT filter on status = 'ACTIVE' — matching every
     * other findActiveXxx() query in this file, "active" here means "not
     * soft-deleted" (deletedAt IS NULL), not a specific business status.
     * A customer marked INACTIVE or BLOCKED hasn't been deleted and may
     * still validly want marketing email; only findAllActiveByStatus and
     * findActiveUpdatedBefore narrow by business status, for their own
     * specific purposes.
     */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND c.email IS NOT NULL
            ORDER BY c.name ASC
            """)
    List<Customer> findAllActiveWithEmail(@Param("tenantId") TenantId tenantId);

    /**
     * The same list for Marketing's contact sync, without anyone who withdrew consent: they have a withdrawn consent record and no
     * consent record that is still active. Customers with no consent record at all stay in (business customers we deal with).
     */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND c.email IS NOT NULL
              AND NOT (
                    EXISTS (SELECT 1 FROM CustomerConsent w WHERE w.tenantId = c.tenantId AND w.customerId = c.id AND w.withdrawnAt IS NOT NULL)
                AND NOT EXISTS (SELECT 1 FROM CustomerConsent a WHERE a.tenantId = c.tenantId AND a.customerId = c.id AND a.withdrawnAt IS NULL))
            ORDER BY c.name ASC
            """)
    List<Customer> findAllActiveWithEmailNotWithdrawn(@Param("tenantId") TenantId tenantId);

    /**
     * Full-text search using Postgres tsvector (GIN indexed in V8).
     *
     * WHY native query?
     * JPQL doesn't support Postgres-specific functions like
     * to_tsquery() or the @@ operator.  We drop to native SQL only
     * where we need DB-specific features.
     *
     * WHY to_tsquery with ':*'?
     * The :* suffix enables prefix matching, so "han" matches "handyflow".
     * This gives "search as you type" feel without a separate search engine.
     *
     * WHY websearch_to_tsquery fallback?
     * We use plainto_tsquery for safety — it handles raw user input without
     * throwing syntax errors that to_tsquery would on special characters.
     */
    @Query(value = """
            SELECT * FROM customers c
            WHERE c.tenant_id = :#{#tenantId.value}
              AND c.deleted_at IS NULL
              AND (c.search_vector @@ to_tsquery('simple', :prefix)
                   OR c.search_vector @@ plainto_tsquery('simple', :term))
            ORDER BY ts_rank(c.search_vector, to_tsquery('simple', :prefix)) DESC,
                     c.name ASC
            """,
            countQuery = """
            SELECT count(*) FROM customers c
            WHERE c.tenant_id = :#{#tenantId.value}
              AND c.deleted_at IS NULL
              AND (c.search_vector @@ to_tsquery('simple', :prefix)
                   OR c.search_vector @@ plainto_tsquery('simple', :term))
            """,
            nativeQuery = true)
    // The query orders its own results. Callers must pass an UNSORTED Pageable: a sort on the
    // Pageable is appended as a second ORDER BY and Postgres rejects it (found in testing, 22 Oct).
    Page<Customer> searchActive(@Param("tenantId") TenantId tenantId,
                                @Param("prefix") String prefix,
                                @Param("term") String term,
                                Pageable pageable);

    /**
     * Email uniqueness check for CREATE.
     *
     * WHY not existsByTenantIdAndEmail?
     * That generated method would also match deleted customers.
     * We want the partial-index-compatible query.
     */
    @Query("""
            SELECT COUNT(c) > 0 FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.email = :email
              AND c.deletedAt IS NULL
            """)
    boolean existsActiveByEmail(@Param("tenantId") TenantId tenantId,
                                @Param("email") String email);

    /** The live customer with this email (lower case), if any. Used to attach a web enquiry to a customer we already have. */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.email = :email
              AND c.deletedAt IS NULL
            """)
    java.util.Optional<Customer> findActiveByEmail(@Param("tenantId") TenantId tenantId,
                                                   @Param("email") String email);

    /**
     * Email uniqueness check for UPDATE.
     * Excludes the customer being updated (so their current email passes).
     *
     * WHY exclude excludeId?
     * Without this, updating a customer's name (not their email) would
     * trigger a false "email already exists" error because their own
     * record matches.
     */
    @Query("""
            SELECT COUNT(c) > 0 FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.email = :email
              AND c.deletedAt IS NULL
              AND c.id <> :excludeId
            """)
    boolean existsActiveByEmailExcluding(@Param("tenantId") TenantId tenantId,
                                         @Param("email") String email,
                                         @Param("excludeId") UUID excludeId);

    /** Every tag in use on this account's active customers, with how many carry it, most used first. */
    @Query(value = """
            SELECT t.tag AS tag, COUNT(*) AS uses
            FROM customer_tags t
            JOIN customers c ON c.id = t.customer_id
            WHERE c.tenant_id = :#{#tenantId.value}
              AND c.deleted_at IS NULL
            GROUP BY t.tag
            ORDER BY COUNT(*) DESC, t.tag ASC
            LIMIT 200
            """, nativeQuery = true)
    List<Object[]> findTagUsage(@Param("tenantId") TenantId tenantId);

    /** Just what the duplicate scan compares: id, name, phone, VAT number. Light enough to read thousands of customers at once. */
    @Query("""
            SELECT c.id, c.name, c.phone, c.taxNumber FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
            ORDER BY c.createdAt ASC, c.id ASC
            """)
    List<Object[]> findDuplicateCandidates(@Param("tenantId") TenantId tenantId, Pageable pageable);

    /** Active customers (not leads) a won lead is compared with before it is converted: id, name, phone, VAT number. */
    @Query("""
            SELECT c.id, c.name, c.phone, c.taxNumber FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND c.customerType = za.co.handyflow.platform.crm.domain.model.CustomerType.CUSTOMER
              AND c.id <> :excludeId
            ORDER BY c.createdAt ASC, c.id ASC
            """)
    List<Object[]> findConvertCandidates(@Param("tenantId") TenantId tenantId, @Param("excludeId") UUID excludeId, Pageable pageable);

    // ── Deleted record queries (for restore feature) ──────────────────────────

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NOT NULL
              AND c.anonymisedAt IS NULL
            ORDER BY c.deletedAt DESC
            """)
    Page<Customer> findAllDeleted(@Param("tenantId") TenantId tenantId, Pageable pageable);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NOT NULL
              AND c.id = :id
            """)
    Optional<Customer> findDeletedById(@Param("tenantId") TenantId tenantId,
                                       @Param("id") UUID id);

    // ── Status / segmentation queries ─────────────────────────────────────────

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND c.status = :status
            """)
    Page<Customer> findAllActiveByStatus(@Param("tenantId") TenantId tenantId,
                                         @Param("status") CustomerStatus status,
                                         Pageable pageable);

    /**
     * Find customers with no activity (booking or invoice) since a cutoff.
     * Used by the InactivityScheduler to auto-flag INACTIVE customers.
     *
     * This is a simple time-based query — ML-based churn scoring can
     * replace this later without changing the interface.
     */
    /**
     * Active customers with no real activity since the cutoff: created before it, and no booking
     * (by booking date) and no invoice created since. Editing a customer record does not count as activity,
     * and neither does a cancelled booking or a draft/cancelled invoice. Mirrors InactivityRules.
     */
    @Query(value = """
            SELECT c.* FROM customers c
            WHERE c.tenant_id = :#{#tenantId.value}
              AND c.deleted_at IS NULL
              AND c.status = 'ACTIVE'
              AND c.created_at < :cutoff
              AND NOT EXISTS (SELECT 1 FROM bookings b
                              WHERE b.customer_id = c.id AND b.tenant_id = c.tenant_id
                                AND b.cancelled_at IS NULL AND b.status NOT IN ('CANCELLED', 'NO_SHOW')
                                AND b.booking_date >= CAST(:cutoff AS date))
              AND NOT EXISTS (SELECT 1 FROM invoices i
                              WHERE i.customer_id = c.id AND i.tenant_id = c.tenant_id
                                AND i.deleted_at IS NULL AND i.status NOT IN ('DRAFT', 'CANCELLED')
                                AND i.created_at >= :cutoff)
            """, nativeQuery = true)
    List<Customer> findActiveWithoutActivitySince(@Param("tenantId") TenantId tenantId,
                                                  @Param("cutoff") Instant cutoff);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
              AND c.status = 'ACTIVE'
              AND c.updatedAt < :cutoff
            """)
    List<Customer> findActiveUpdatedBefore(@Param("tenantId") TenantId tenantId,
                                           @Param("cutoff") Instant cutoff);

    // ── Export queries (unbounded — intentional, streaming to Writer) ─────────

    /**
     * Return all active customers for CSV export.
     *
     * WHY List and not Page?
     * Export is a one-shot "give me everything" operation.
     * CustomerExportService streams each row directly to the HTTP response
     * Writer — no pagination needed.  For tenants with > 50k customers,
     * replace with JPA Scroll (Spring Data 3.1+) to avoid loading all rows
     * into the first-level cache at once.
     */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
            ORDER BY c.name ASC
            """)
    List<Customer> findAllActiveForExport(@Param("tenantId") TenantId tenantId);

    /**
     * Return ALL customers including deleted — for POPIA full data export.
     * Only called by the "All customers incl. deleted" export endpoint
     * which requires CUSTOMER_EXPORT_ALL authority.
     */
    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId
            ORDER BY c.deletedAt DESC NULLS FIRST, c.name ASC
            """)
    List<Customer> findAllForExport(@Param("tenantId") TenantId tenantId);

    // ── CrmFacade queries ─────────────────────────────────────────────────────

    /** Used by CrmFacadeImpl — checks existence without loading the full entity. */
    @Query("""
            SELECT COUNT(c) > 0 FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.id = :id
              AND c.deletedAt IS NULL
            """)
    boolean existsActiveById(@Param("tenantId") TenantId tenantId, @Param("id") UUID id);

    // ── Cross-module conflict checks (native SQL — no Booking/Invoice @Entity needed) ──

    /**
     * Count active (non-cancelled, non-completed) bookings for a customer.
     *
     * WHY native query?
     * The bookings table belongs to the Bookings module.  CRM has no @Entity
     * mapping for Booking.  A native query lets us read across module
     * boundaries at the DB level without importing Booking domain objects
     * into CRM — the correct cross-module read pattern for a modular monolith.
     *
     * "Active" mirrors the definition in V93 customer_360_summary view:
     *   cancelled_at IS NULL AND status NOT IN ('CANCELLED', 'NO_SHOW', 'COMPLETED')
     */
    @Query(value = """
            SELECT COUNT(*)
            FROM bookings b
            WHERE b.customer_id = :customerId
              AND b.tenant_id   = :#{#tenantId.value}
              AND b.cancelled_at IS NULL
              AND b.status NOT IN ('CANCELLED', 'NO_SHOW', 'COMPLETED')
            """, nativeQuery = true)
    long countActiveBookings(
            @Param("tenantId") TenantId tenantId,
            @Param("customerId") UUID customerId
    );

    /**
     * Count unpaid invoices for a customer.
     *
     * "Unpaid" = a DRAFT, or an ISSUED, PARTIALLY_PAID or OVERDUE invoice with something left to pay
     * (total less paid, credited and written off). Invoices have no SENT status; the old filter
     * on it let customers with open invoices be deleted. Mirrors InvoiceBalanceRules.blocksDelete.
     */
    @Query(value = """
            SELECT COUNT(*)
            FROM invoices i
            WHERE i.customer_id = :customerId
              AND i.tenant_id   = :#{#tenantId.value}
              AND i.deleted_at  IS NULL
              AND (i.status = 'DRAFT'
                   OR (i.status IN ('ISSUED', 'PARTIALLY_PAID', 'OVERDUE')
                       AND i.total - i.amount_paid - i.credited_amount - i.written_off_amount > 0))
            """, nativeQuery = true)
    long countUnpaidInvoices(
            @Param("tenantId") TenantId tenantId,
            @Param("customerId") UUID customerId
    );

    /**
     * Returns all active customer names for this tenant — used for fuzzy
     * duplicate detection on manual create.
     *
     * WHY return List<String> and not List<Customer>?
     * We only need the name field for the Jaro-Winkler comparison.
     * Loading full Customer entities (with address JSONB, tags, activities)
     * for a name-only check wastes memory and adds N×1 risks as the
     * tenant's customer count grows.  A scalar projection is the right tool.
     *
     * WHY fetch all names instead of doing fuzzy matching in SQL?
     * PostgreSQL has no built-in Jaro-Winkler function.  The pg_trgm
     * extension has similarity() but it uses trigrams (good for search, poor
     * for name matching).  Running Jaro-Winkler in Java on O(N) names is
     * fast up to ~50,000 customers per tenant — well beyond HandyFlow's
     * near-term scale.  Add a materialized view or pg_trgm index when you
     * hit that ceiling.
     */
    @Query("""
            SELECT c.name FROM Customer c
            WHERE c.tenantId = :tenantId
              AND c.deletedAt IS NULL
            """)
    List<String> findAllActiveNames(@Param("tenantId") TenantId tenantId);

    /**
     * Returns all active customer names excluding a specific customer.
     * Used during UPDATE to check for name similarity without falsely
     * matching the customer being edited against itself.
     */
    @Query("""
            SELECT c.name FROM Customer c
            WHERE c.tenantId  = :tenantId
              AND c.deletedAt IS NULL
              AND c.id <> :excludeId
            """)
    List<String> findAllActiveNamesExcluding(@Param("tenantId") TenantId tenantId,
                                             @Param("excludeId") UUID excludeId);


    /**
     * Returns all distinct tenant IDs that have at least one active customer.
     *
     * WHY this query instead of TenantRepository.findAllActive()?
     * TenantRepository lives in the Tenant module — importing it into CRM
     * creates a cross-module dependency that violates module boundaries and
     * breaks compilation if the package path changes.
     *
     * Querying distinct tenant_ids from the customers table is safe because:
     * 1. CRM already owns the customers table — no boundary violation.
     * 2. A tenant with no customers produces an empty list — the scheduler
     *    correctly skips it with zero work done.
     * 3. A suspended tenant's customers will still be present, but the
     *    scheduler marking them INACTIVE is harmless (they're already inactive
     *    from a business perspective).  If you need to exclude suspended
     *    tenants, add a cross-module join only when that requirement is confirmed.
     */
    @Query(value = """
            SELECT DISTINCT c.tenant_id
            FROM customers c
            WHERE c.deleted_at IS NULL
            """, nativeQuery = true)
    List<UUID> findDistinctActiveTenantIds();

    // ── Company hierarchy ────────────────────────────────────────────────────

    /** Every active company that has a parent, as (id, parentId) pairs. */
    @Query("""
            SELECT c.id, c.parentCustomerId FROM Customer c
            WHERE c.tenantId = :tenantId AND c.deletedAt IS NULL AND c.parentCustomerId IS NOT NULL
            """)
    List<Object[]> findParentLinks(@Param("tenantId") TenantId tenantId);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.tenantId = :tenantId AND c.deletedAt IS NULL AND c.id IN :ids
            """)
    List<Customer> findActiveByIds(@Param("tenantId") TenantId tenantId, @Param("ids") java.util.Collection<UUID> ids);

    @Query("""
            SELECT COUNT(c) FROM Customer c
            WHERE c.tenantId = :tenantId AND c.deletedAt IS NULL AND c.parentCustomerId = :parentId
            """)
    long countActiveBranches(@Param("tenantId") TenantId tenantId, @Param("parentId") UUID parentId);
}
