package za.co.handyflow.platform.supplychain.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.supplychain.domain.model.ScStockCountLine;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScStockCountLineRepository extends JpaRepository<ScStockCountLine, UUID> {

    @Query("SELECT l FROM ScStockCountLine l WHERE l.countId = :countId AND l.tenantId = :tenantId ORDER BY l.id")
    List<ScStockCountLine> findForCount(@Param("countId") UUID countId, @Param("tenantId") UUID tenantId);

    Optional<ScStockCountLine> findByIdAndTenantId(UUID id, UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM ScStockCountLine l WHERE l.id = :id AND l.tenantId = :tenantId")
    Optional<ScStockCountLine> lockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    /** Lines still waiting for a manager, oldest first. */
    @Query("SELECT l FROM ScStockCountLine l WHERE l.tenantId = :tenantId AND l.status = 'NEEDS_REVIEW' ORDER BY l.countedAt")
    List<ScStockCountLine> findNeedingReview(@Param("tenantId") UUID tenantId);

    /** Rejected lines whose item has not been counted again since (a later count submitted clears it): the investigation list. */
    @Query("SELECT l FROM ScStockCountLine l WHERE l.tenantId = :tenantId AND l.status = 'REJECTED_INVESTIGATE' "
         + "AND NOT EXISTS (SELECT 1 FROM ScStockCountLine l2 JOIN ScStockCount c2 ON c2.id = l2.countId "
         + "WHERE l2.tenantId = l.tenantId AND l2.inventoryId = l.inventoryId AND l2.countedQty IS NOT NULL AND c2.status IN ('SUBMITTED', 'CLOSED') "
         + "AND c2.submittedAt > (SELECT c1.submittedAt FROM ScStockCount c1 WHERE c1.id = l.countId)) ORDER BY l.reviewedAt")
    List<ScStockCountLine> findToInvestigate(@Param("tenantId") UUID tenantId);

    /**
     * Whether an item varied, in each of its earlier counted lines, newest first (at most {@code page} of them), leaving out the count being
     * worked on. Feeds StockCountRules.repeated. Only lines with a counted quantity from a submitted or closed count are history.
     */
    @Query("SELECT CASE WHEN l.varianceQty IS NOT NULL AND l.varianceQty <> 0 THEN true ELSE false END FROM ScStockCountLine l "
         + "JOIN ScStockCount c ON c.id = l.countId WHERE l.tenantId = :tenantId AND l.inventoryId = :inventoryId AND l.countId <> :excludeCountId "
         + "AND l.countedQty IS NOT NULL AND c.status IN ('SUBMITTED', 'CLOSED') ORDER BY c.submittedAt DESC")
    List<Boolean> earlierVariances(@Param("tenantId") UUID tenantId, @Param("inventoryId") UUID inventoryId,
                                   @Param("excludeCountId") UUID excludeCountId, org.springframework.data.domain.Pageable page);
}
