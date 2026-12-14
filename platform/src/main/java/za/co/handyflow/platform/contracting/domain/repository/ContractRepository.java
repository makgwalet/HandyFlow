package za.co.handyflow.platform.contracting.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.contracting.domain.model.Contract;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContractRepository extends JpaRepository<Contract, UUID> {

    @Query("""
        SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value}
        AND c.deletedAt IS NULL
        AND (:status IS NULL OR c.status = :status)
        AND (:type IS NULL OR c.contractType = :type)
        ORDER BY c.createdAt DESC
        """)
    Page<Contract> findAllActive(TenantId tenantId, String status,
                                 String type, Pageable pageable);

    /** As {@link #findAllActive}, leaving out the contracts in {@code hidden} (confidential ones this user may not open). Never pass an empty list. */
    @Query("""
        SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value}
        AND c.deletedAt IS NULL
        AND (:status IS NULL OR c.status = :status)
        AND (:type IS NULL OR c.contractType = :type)
        AND c.id NOT IN :hidden
        ORDER BY c.createdAt DESC
        """)
    Page<Contract> findAllVisible(TenantId tenantId, String status, String type,
                                  @org.springframework.data.repository.query.Param("hidden") java.util.Collection<UUID> hidden, Pageable pageable);

    /** As {@link #findAllVisible}, narrowed to contracts whose number, title or a party's name contains the text ({@code pattern} from ContractSearchRules). */
    @Query("""
        SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value}
        AND c.deletedAt IS NULL
        AND (:status IS NULL OR c.status = :status)
        AND (:type IS NULL OR c.contractType = :type)
        AND c.id NOT IN :hidden
        AND (LOWER(c.title) LIKE :pattern ESCAPE '\\'
             OR LOWER(c.contractNumber) LIKE :pattern ESCAPE '\\'
             OR EXISTS (SELECT 1 FROM ContractParty p WHERE p.contractId = c.id
                        AND (LOWER(p.fullName) LIKE :pattern ESCAPE '\\' OR LOWER(p.companyName) LIKE :pattern ESCAPE '\\')))
        ORDER BY c.createdAt DESC
        """)
    Page<Contract> searchVisible(TenantId tenantId, String status, String type,
                                 @org.springframework.data.repository.query.Param("hidden") java.util.Collection<UUID> hidden,
                                 @org.springframework.data.repository.query.Param("pattern") String pattern, Pageable pageable);

    @Query("SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.id = :id AND c.deletedAt IS NULL")
    Optional<Contract> findActiveById(TenantId tenantId, UUID id);

    /** Public verification: across tenants on purpose (the code is unique and unguessable); deleted drafts never match. */
    @Query("SELECT c FROM Contract c WHERE c.verifyCode = :code AND c.deletedAt IS NULL")
    Optional<Contract> findByVerifyCode(@org.springframework.data.repository.query.Param("code") String code);

    @Query("SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.status = 'SIGNED' AND c.endDate <= :today AND c.deletedAt IS NULL")
    List<Contract> findExpired(TenantId tenantId, LocalDate today);

    @Query("SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.status = 'SIGNED' AND c.endDate = :alertDate AND c.deletedAt IS NULL")
    List<Contract> findExpiringOn(TenantId tenantId, LocalDate alertDate);

    @Query("SELECT COUNT(c) FROM Contract c WHERE c.tenantId = :#{#tenantId.value}")
    long countByTenant(TenantId tenantId);

    // NEW: replaces ContractExpiryScheduler's findAllTenantIds() previously
    // implemented as findAll().stream().map(Contract::getTenantId) — that
    // loaded every Contract row across every tenant (full TEXT body column
    // included) into memory just to extract a Set<UUID>. This is the actual
    // lightweight version of that query — a single-column DISTINCT, not a
    // full entity load.
    @Query("SELECT DISTINCT c.tenantId FROM Contract c WHERE c.deletedAt IS NULL")
    List<UUID> findDistinctActiveTenantIds();

    // NEW: replaces the exact-date findExpiringOn() as the basis for renewal
    // reminders. Range-based (endDate between today and today+30) rather than
    // an exact match on a single future date, so a scheduler run that was
    // missed on the exact day a threshold fell due can still catch up on the
    // next run — see Contract.isReminderSent()/markReminderSent() for the
    // idempotency half of this fix.
    @Query("SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.status = 'SIGNED' " +
            "AND c.endDate IS NOT NULL AND c.endDate > :today AND c.endDate <= :cutoff AND c.deletedAt IS NULL")
    List<Contract> findSignedExpiringWithin(TenantId tenantId, LocalDate today, LocalDate cutoff);

    /** Signed auto-renewing contracts whose end date has passed. They are neither expired nor extended until someone decides. */
    @Query("SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.status = 'SIGNED' AND c.autoRenew = true "
            + "AND c.endDate IS NOT NULL AND c.endDate < :today AND c.deletedAt IS NULL")
    List<Contract> findSignedAutoRenewPastEnd(TenantId tenantId, LocalDate today);

    /** Contracts made for one business record, oldest first (the original, then its addenda). */
    @Query("SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.refType = :refType AND c.refId = :refId AND c.deletedAt IS NULL ORDER BY c.createdAt")
    List<Contract> findByReference(TenantId tenantId, String refType, UUID refId);

    /** Contracts not linked to any record yet, newest first. */
    @Query("SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.refId IS NULL AND c.deletedAt IS NULL ORDER BY c.createdAt DESC")
    List<Contract> findUnlinked(TenantId tenantId, org.springframework.data.domain.Pageable page);


    // ── Executed copy and records retention (V581) ───────────────────────────

    /** Same row, locked until the transaction ends (executed copy, disposal). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Contract c WHERE c.tenantId = :tenantId AND c.id = :id AND c.deletedAt IS NULL")
    Optional<Contract> findForUpdate(@org.springframework.data.repository.query.Param("tenantId") UUID tenantId,
                                     @org.springframework.data.repository.query.Param("id") UUID id);

    /**
     * Takes the row lock before anything else is read, so two people signing at the same moment run one after the other and the
     * second sees the first's signature. Returns the row (already loaded under the lock); callers read it again through findActive.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Contract c WHERE c.tenantId = :tenantId AND c.id = :id AND c.deletedAt IS NULL")
    java.util.List<Contract> lockRow(@org.springframework.data.repository.query.Param("tenantId") UUID tenantId,
                                     @org.springframework.data.repository.query.Param("id") UUID id);

    /** Contracts out for signing since before the cutoff (all tenants), for the signer-reminder job. */
    @Query("SELECT c FROM Contract c WHERE c.status = 'SENT' AND c.deletedAt IS NULL AND c.sentAt <= :cutoff")
    java.util.List<Contract> findOutForSigningSince(@org.springframework.data.repository.query.Param("cutoff") java.time.Instant cutoff);

    /** Contracts no longer in force whose retention clock has not been started yet (all tenants, for the nightly sync). */
    @Query("""
            SELECT c FROM Contract c
            WHERE c.status IN ('EXPIRED', 'TERMINATED', 'ARCHIVED') AND c.retentionClockAt IS NULL AND c.deletedAt IS NULL
            ORDER BY c.updatedAt
            """)
    List<Contract> findEndedWithoutRetentionClock(org.springframework.data.domain.Pageable page);

    /** Signed contracts that have no stored executed copy yet (all tenants, for the nightly sync). */
    @Query("""
            SELECT c FROM Contract c
            WHERE c.status IN ('SIGNED', 'EXPIRED', 'TERMINATED', 'ARCHIVED') AND c.executedStorageKey IS NULL
              AND c.disposedAt IS NULL AND c.deletedAt IS NULL
            ORDER BY c.signedAt
            """)
    List<Contract> findExecutedWithoutCopy(org.springframework.data.domain.Pageable page);

    // ── Dashboard aggregates ──────────────────────────────────────────────────

    @Query("SELECT c.status, COUNT(c) FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.deletedAt IS NULL AND c.id NOT IN :hidden GROUP BY c.status")
    List<Object[]> countByStatus(TenantId tenantId, @org.springframework.data.repository.query.Param("hidden") java.util.Collection<UUID> hidden);

    @Query("SELECT c.contractType, COUNT(c) FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.deletedAt IS NULL AND c.id NOT IN :hidden GROUP BY c.contractType")
    List<Object[]> countByType(TenantId tenantId, @org.springframework.data.repository.query.Param("hidden") java.util.Collection<UUID> hidden);

    @Query("SELECT COALESCE(SUM(c.valueAmount), 0) FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.status = :status AND c.deletedAt IS NULL AND c.id NOT IN :hidden")
    java.math.BigDecimal sumValueByStatus(TenantId tenantId, String status, @org.springframework.data.repository.query.Param("hidden") java.util.Collection<UUID> hidden);

    /** Signed contracts ending from today up to and including the cutoff, soonest first. */
    @Query("SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.status = 'SIGNED' AND c.endDate IS NOT NULL "
            + "AND c.endDate >= :today AND c.endDate <= :cutoff AND c.deletedAt IS NULL AND c.id NOT IN :hidden ORDER BY c.endDate")
    List<Contract> findSignedEndingBetween(TenantId tenantId, LocalDate today, LocalDate cutoff, @org.springframework.data.repository.query.Param("hidden") java.util.Collection<UUID> hidden);

    // ── Reporting (projections, so contract bodies are never loaded) ───────────

    /** Contract number, title, sent and signed times for contracts signed in the window. */
    @Query("SELECT c.contractNumber, c.title, c.sentAt, c.signedAt FROM Contract c WHERE c.tenantId = :#{#tenantId.value} "
            + "AND c.status = 'SIGNED' AND c.sentAt IS NOT NULL AND c.signedAt >= :from AND c.signedAt < :to AND c.deletedAt IS NULL AND c.id NOT IN :hidden")
    List<Object[]> signingTimes(TenantId tenantId, java.time.Instant from, java.time.Instant to, @org.springframework.data.repository.query.Param("hidden") java.util.Collection<UUID> hidden);

    /** Type, value, end date and currency of every signed contract. */
    @Query("SELECT c.contractType, c.valueAmount, c.endDate, c.currency FROM Contract c WHERE c.tenantId = :#{#tenantId.value} "
            + "AND c.status = 'SIGNED' AND c.deletedAt IS NULL AND c.id NOT IN :hidden")
    List<Object[]> signedPortfolio(TenantId tenantId, @org.springframework.data.repository.query.Param("hidden") java.util.Collection<UUID> hidden);

    /** The contract register, for export. */
    @Query("SELECT c.contractNumber, c.title, c.contractType, c.status, c.valueAmount, c.currency, c.startDate, c.endDate, c.autoRenew, "
            + "c.renewalNoticeDays, c.sentAt, c.signedAt FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.deletedAt IS NULL AND c.id NOT IN :hidden ORDER BY c.createdAt DESC")
    List<Object[]> register(TenantId tenantId, @org.springframework.data.repository.query.Param("hidden") java.util.Collection<UUID> hidden, org.springframework.data.domain.Pageable page);

    /** The new draft made from a withdrawn contract, if one exists. */
    @Query("SELECT c FROM Contract c WHERE c.tenantId = :#{#tenantId.value} AND c.revisionOfContractId = :id AND c.deletedAt IS NULL")
    Optional<Contract> findRevisionOf(TenantId tenantId, UUID id);
}
