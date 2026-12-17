package za.co.handyflow.platform.pos.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Cards (G2). The status, balance and lookup columns change only through the guarded updates below, called by the service with the card locked. */
public interface PosCardRepository extends JpaRepository<PosCard, UUID> {

    @Query("SELECT c FROM PosCard c WHERE c.tenantId = :tenantId AND c.codeHash = :hash")
    Optional<PosCard> findByHash(TenantId tenantId, String hash);

    @Query("SELECT c FROM PosCard c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<PosCard> findOne(TenantId tenantId, UUID id);

    /** Locks the row for the rest of the transaction, so two tills cannot spend the same balance. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM PosCard c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<PosCard> lockOne(TenantId tenantId, UUID id);

    /** The card a sale made, so a retried sale finds it instead of making a second. */
    @Query("SELECT c FROM PosCard c WHERE c.tenantId = :tenantId AND c.sourceSaleId = :saleId")
    Optional<PosCard> findBySourceSale(TenantId tenantId, UUID saleId);

    /** The store credit a refund made, so asking again finds it instead of making a second. */
    @Query("SELECT c FROM PosCard c WHERE c.tenantId = :tenantId AND c.sourceRefundId = :refundId")
    Optional<PosCard> findBySourceRefund(TenantId tenantId, UUID refundId);

    @Query("SELECT c FROM PosCard c WHERE c.tenantId = :tenantId AND c.customerId = :customerId ORDER BY c.issuedAt DESC")
    List<PosCard> findByCustomer(TenantId tenantId, UUID customerId);

    @Query("SELECT c FROM PosCard c WHERE c.tenantId = :tenantId AND c.status = 'ACTIVE' AND c.expiresAt IS NOT NULL AND c.expiresAt <= :now ORDER BY c.expiresAt")
    List<PosCard> findDueToExpire(TenantId tenantId, Instant now);

    /** Value issued today by the business, for the owner's daily limit. */
    @Query("SELECT COALESCE(SUM(c.faceValue), 0) FROM PosCard c WHERE c.tenantId = :tenantId AND c.issuedAt >= :since")
    BigDecimal issuedSince(TenantId tenantId, Instant since);

    /** The liability report's total: what is owed on active cards. */
    @Query("SELECT COALESCE(SUM(c.balance), 0) FROM PosCard c WHERE c.tenantId = :tenantId AND c.status = 'ACTIVE'")
    BigDecimal outstandingBalance(TenantId tenantId);

    /** Sets the balance after a new entry, only if it still equals what the caller read; returns 0 if another change got in first. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PosCard c SET c.balance = :newBalance WHERE c.id = :id AND c.tenantId = :tenantId AND c.balance = :expected")
    int moveBalance(TenantId tenantId, UUID id, BigDecimal expected, BigDecimal newBalance);

    /** PENDING to ACTIVE, once. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PosCard c SET c.status = 'ACTIVE', c.activatedAt = :now WHERE c.id = :id AND c.tenantId = :tenantId AND c.status = 'PENDING'")
    int activate(TenantId tenantId, UUID id, Instant now);

    /** ACTIVE or PENDING to CANCELLED with the balance already taken off by the CANCEL entry (the table's check insists on a zero balance). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PosCard c SET c.status = 'CANCELLED', c.balance = 0, c.cancelledBy = :by, c.cancelledAt = :now, c.cancelReason = :reason "
            + "WHERE c.id = :id AND c.tenantId = :tenantId AND c.status IN ('PENDING', 'ACTIVE')")
    int cancel(TenantId tenantId, UUID id, UUID by, Instant now, String reason);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PosCard c SET c.status = 'EXPIRED', c.balance = 0 WHERE c.id = :id AND c.tenantId = :tenantId AND c.status = 'ACTIVE'")
    int expire(TenantId tenantId, UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE PosCard c SET c.failedLookups = :failures, c.lockedUntil = :lockedUntil WHERE c.id = :id AND c.tenantId = :tenantId")
    int setLookupState(TenantId tenantId, UUID id, int failures, Instant lockedUntil);

    /** Count and balance by kind and status, for the liability report. */
    @Query("SELECT c.kind, c.status, COUNT(c), COALESCE(SUM(c.balance), 0) FROM PosCard c WHERE c.tenantId = :tenantId GROUP BY c.kind, c.status ORDER BY c.kind, c.status")
    List<Object[]> balanceByKindStatus(TenantId tenantId);

    /** What active cards hold that will expire between {@code from} and {@code to}. */
    @Query("SELECT COALESCE(SUM(c.balance), 0) FROM PosCard c WHERE c.tenantId = :tenantId AND c.status = 'ACTIVE' AND c.expiresAt > :from AND c.expiresAt <= :to")
    BigDecimal expiringBalance(TenantId tenantId, Instant from, Instant to);

    /** What active cards hold that has already reached its expiry date but has not been expired yet (waiting for the expiry run). */
    @Query("SELECT COALESCE(SUM(c.balance), 0) FROM PosCard c WHERE c.tenantId = :tenantId AND c.status = 'ACTIVE' AND c.expiresAt IS NOT NULL AND c.expiresAt <= :now")
    BigDecimal dueBalance(TenantId tenantId, Instant now);
}
