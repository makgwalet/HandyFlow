package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface PosCashSessionRepository extends JpaRepository<PosCashSession, UUID> {

    /** The currently open session for a tenant (there should only ever be one). */
    @Query("SELECT s FROM PosCashSession s WHERE s.tenantId = :tenantId AND s.status = 'OPEN'")
    Optional<PosCashSession> findOpenSession(TenantId tenantId);

    /** The open session on one till (phase 1B-2b). */
    @Query("SELECT s FROM PosCashSession s WHERE s.tenantId = :tenantId AND s.tillId = :tillId AND s.status = 'OPEN'")
    Optional<PosCashSession> findOpenSessionOnTill(TenantId tenantId, UUID tillId);

    Optional<PosCashSession> findByIdAndTenantId(UUID id, TenantId tenantId);

    /** POS-1 (B13): the same, holding a write lock until the transaction ends. Used when a shift is closed. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT s FROM PosCashSession s WHERE s.id = :id AND s.tenantId = :tenantId")
    Optional<PosCashSession> findByIdAndTenantIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id, @org.springframework.data.repository.query.Param("tenantId") TenantId tenantId);

    @Query("SELECT COUNT(s) FROM PosCashSession s WHERE s.tenantId = :tenantId AND s.status = 'OPEN'")
    long countOpen(TenantId tenantId);

    @Query("SELECT COUNT(s) > 0 FROM PosCashSession s WHERE s.tenantId = :tenantId AND s.tillId = :tillId AND s.status = 'OPEN'")
    boolean hasOpenSessionOnTill(TenantId tenantId, UUID tillId);

    @Query("SELECT COUNT(s) > 0 FROM PosCashSession s WHERE s.tenantId = :tenantId AND s.tillId IS NOT NULL AND s.status = 'OPEN'")
    boolean hasOpenTillSession(TenantId tenantId);

    /** Closed sessions whose sales journal failed the last time it was tried, newest first (phase 1B-4b). */
    @Query("SELECT s FROM PosCashSession s WHERE s.tenantId = :tenantId AND s.journalStatus = 'FAILED' ORDER BY s.closedAt DESC")
    Page<PosCashSession> findJournalFailed(TenantId tenantId, Pageable pageable);

    /**
     * Closed sessions with no record of a posting attempt (F1), newest first. Only sessions closed since the business's
     * first recorded attempt are listed: older ones predate posting status, and nothing is guessed for them. A session
     * closed after {@code cutoff} is left out so one that is being posted right now is not reported.
     */
    @Query("""
        SELECT s FROM PosCashSession s
        WHERE s.tenantId = :tenantId AND s.status = 'CLOSED' AND s.journalStatus IS NULL AND s.closedAt < :cutoff
        AND s.closedAt >= (SELECT MIN(x.closedAt) FROM PosCashSession x WHERE x.tenantId = :tenantId AND x.journalStatus IS NOT NULL)
        ORDER BY s.closedAt DESC
        """)
    java.util.List<PosCashSession> findJournalNeverAttempted(TenantId tenantId, java.time.Instant cutoff, Pageable pageable);

    /** Closed sessions still PENDING after {@code cutoff} (P5): a post was due and no outcome was ever recorded. */
    @Query("SELECT s FROM PosCashSession s WHERE s.tenantId = :tenantId AND s.journalStatus = 'PENDING' AND s.closedAt < :cutoff ORDER BY s.closedAt DESC")
    java.util.List<PosCashSession> findJournalPending(TenantId tenantId, java.time.Instant cutoff, Pageable pageable);

    @Query("SELECT s FROM PosCashSession s WHERE s.tenantId = :tenantId ORDER BY s.openedAt DESC")
    Page<PosCashSession> findAll(TenantId tenantId, Pageable pageable);

    @Query("SELECT COALESCE(MAX(CAST(SUBSTRING(s.sessionNumber, 4) AS int)), 0) FROM PosCashSession s WHERE s.tenantId = :tenantId")
    int findMaxSessionSequence(TenantId tenantId);
}
