package za.co.handyflow.platform.accounting.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.accounting.domain.model.AccJournalEntry;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccJournalEntryRepository extends JpaRepository<AccJournalEntry, UUID> {

    @Query("""
        SELECT e FROM AccJournalEntry e
        WHERE e.tenantId = :#{#tenantId.value} AND e.deletedAt IS NULL
        AND (:status IS NULL OR e.status = :status)
        ORDER BY e.entryDate DESC
        """)
    Page<AccJournalEntry> findAllActive(TenantId tenantId, String status, Pageable pageable);

    /**
     * The journal list with its filters (audit finding 1.9). Nothing here is null: see ListFilterRules, which turns a filter
     * that was not given into one that matches everything. {@code q} is a lower-case LIKE pattern escaped with '!'.
     */
    @Query("""
        SELECT e FROM AccJournalEntry e
        WHERE e.tenantId = :#{#tenantId.value} AND e.deletedAt IS NULL
        AND (:status IS NULL OR e.status = :status)
        AND e.entryDate >= :from AND e.entryDate <= :to
        AND (LOWER(e.entryNumber) LIKE :q ESCAPE '!' OR LOWER(e.description) LIKE :q ESCAPE '!'
             OR LOWER(COALESCE(e.reference, '')) LIKE :q ESCAPE '!')
        AND (:anyAccount = true OR EXISTS (SELECT 1 FROM AccJournalLine l WHERE l.journalEntryId = e.id AND l.accountId = :accountId))
        """)
    Page<AccJournalEntry> findFiltered(TenantId tenantId, String status, LocalDate from, LocalDate to, String q,
                                       boolean anyAccount, UUID accountId, Pageable pageable);

    @Query("SELECT e FROM AccJournalEntry e WHERE e.tenantId = :#{#tenantId.value} AND e.id = :id AND e.deletedAt IS NULL")
    Optional<AccJournalEntry> findActiveById(TenantId tenantId, UUID id);

    /**
     * Journals that count in the books between two dates: POSTED, and REVERSED ones too. Posting a reversal marks the
     * original REVERSED, but the original's lines still happened: the reversal is its equal and opposite, so both must be
     * counted or every report is out by the reversed amount (finance patch F11).
     */
    @Query("SELECT e FROM AccJournalEntry e WHERE e.tenantId = :#{#tenantId.value} AND e.entryDate BETWEEN :from AND :to AND e.status IN ('POSTED', 'REVERSED') AND e.deletedAt IS NULL ORDER BY e.entryDate")
    List<AccJournalEntry> findPostedInRange(TenantId tenantId, LocalDate from, LocalDate to);

    /** Everything that counts in the books up to and including a date: the base for "as at" reports. */
    @Query("SELECT e FROM AccJournalEntry e WHERE e.tenantId = :#{#tenantId.value} AND e.entryDate <= :to AND e.status IN ('POSTED', 'REVERSED') AND e.deletedAt IS NULL ORDER BY e.entryDate")
    List<AccJournalEntry> findPostedUpTo(TenantId tenantId, LocalDate to);

    /** The date of the earliest journal that counts in the books, or null when there is none: a take-on must not come after it. */
    @Query("SELECT MIN(e.entryDate) FROM AccJournalEntry e WHERE e.tenantId = :#{#tenantId.value} AND e.status IN ('POSTED', 'REVERSED') AND e.deletedAt IS NULL")
    LocalDate findEarliestEntryDate(TenantId tenantId);

    /** The journal that holds a given line, for this company only (used to check a bank match). */
    @Query("SELECT e FROM AccJournalEntry e JOIN e.lines l WHERE e.tenantId = :#{#tenantId.value} AND l.id = :lineId AND e.deletedAt IS NULL")
    Optional<AccJournalEntry> findByLineId(TenantId tenantId, UUID lineId);

    /** The live (not reversed, not discarded) journal for a business event, if any (finance patch F3). */
    @Query("SELECT e FROM AccJournalEntry e WHERE e.tenantId = :#{#tenantId.value} AND e.sourceKey = :sourceKey AND e.status <> 'REVERSED' AND e.deletedAt IS NULL")
    Optional<AccJournalEntry> findLiveBySourceKey(TenantId tenantId, String sourceKey);

    /** The reversal of {@code originalId} that is drafted or posted, if any (finance patch F2). */
    @Query("SELECT e FROM AccJournalEntry e WHERE e.tenantId = :#{#tenantId.value} AND e.reversesEntryId = :originalId AND e.deletedAt IS NULL")
    Optional<AccJournalEntry> findReversalOf(TenantId tenantId, UUID originalId);

    @Query("SELECT COUNT(e) FROM AccJournalEntry e WHERE e.tenantId = :#{#tenantId.value}")
    long countByTenant(TenantId tenantId);
}