package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosCardEntry;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosCardEntryRepository extends JpaRepository<PosCardEntry, UUID> {

    @Query("SELECT e FROM PosCardEntry e WHERE e.tenantId = :tenantId AND e.cardId = :cardId ORDER BY e.createdAt, e.id")
    List<PosCardEntry> findByCard(TenantId tenantId, UUID cardId);

    @Query("SELECT e FROM PosCardEntry e WHERE e.tenantId = :tenantId AND e.idempotencyKey = :key")
    Optional<PosCardEntry> findByKey(TenantId tenantId, String key);

    /** The true balance: the sum of the entries. */
    @Query("SELECT COALESCE(SUM(e.amount), 0) FROM PosCardEntry e WHERE e.tenantId = :tenantId AND e.cardId = :cardId")
    BigDecimal sumByCard(TenantId tenantId, UUID cardId);

    /** What a sale has taken from one card, as a positive figure, for the refund-to-card limit. */
    @Query("SELECT COALESCE(-SUM(e.amount), 0) FROM PosCardEntry e WHERE e.tenantId = :tenantId AND e.cardId = :cardId AND e.entryType = 'REDEEM' AND e.referenceId = :saleId")
    BigDecimal redeemedBySale(TenantId tenantId, UUID cardId, UUID saleId);

    /** Cards whose cached balance has drifted from their entries: should always be empty. For the reconciliation check. */
    @Query("SELECT c.id FROM PosCard c WHERE c.tenantId = :tenantId AND c.balance <> "
            + "(SELECT COALESCE(SUM(e.amount), 0) FROM PosCardEntry e WHERE e.cardId = c.id)")
    List<UUID> cardsOutOfBalance(TenantId tenantId);

    /** How many redemptions a sale made. Above zero means the sale was paid, wholly or in part, by gift card. */
    @Query("SELECT COUNT(e) FROM PosCardEntry e WHERE e.tenantId = :tenantId AND e.entryType = 'REDEEM' AND e.referenceId = :saleId")
    long countRedemptionsForSale(TenantId tenantId, UUID saleId);

    /** The cards a sale took money from, oldest first. */
    @Query("SELECT e.cardId FROM PosCardEntry e WHERE e.tenantId = :tenantId AND e.entryType = 'REDEEM' AND e.referenceId = :saleId GROUP BY e.cardId ORDER BY MIN(e.createdAt)")
    List<UUID> cardsRedeemedBy(TenantId tenantId, UUID saleId);

    /** What has gone back to a card for a sale (refunds and voids both write their entries against the original sale). */
    @Query("SELECT COALESCE(SUM(e.amount), 0) FROM PosCardEntry e WHERE e.tenantId = :tenantId AND e.cardId = :cardId AND e.entryType = 'RETURN_TO_CARD' AND e.referenceId = :saleId")
    BigDecimal returnedForSale(TenantId tenantId, UUID cardId, UUID saleId);

    /** Entry totals by type, for the liability report. */
    @Query("SELECT e.entryType, COALESCE(SUM(e.amount), 0) FROM PosCardEntry e WHERE e.tenantId = :tenantId GROUP BY e.entryType")
    List<Object[]> sumByType(TenantId tenantId);
}
