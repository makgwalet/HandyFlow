package za.co.handyflow.platform.supplychain.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.supplychain.domain.model.ScStockMovement;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScStockMovementRepository extends JpaRepository<ScStockMovement, UUID> {

    /** SC6: true once a stock record has any movement, so its quantity can no longer be set by the opening-stock call. */
    boolean existsByInventoryId(UUID inventoryId);

    @Query("SELECT m FROM ScStockMovement m WHERE m.inventoryId = :inventoryId ORDER BY m.createdAt DESC")
    Page<ScStockMovement> findByInventoryId(@Param("inventoryId") UUID inventoryId, Pageable pageable);

    @Query("SELECT m FROM ScStockMovement m WHERE m.referenceType = :refType AND m.referenceId = :refId")
    List<ScStockMovement> findByReference(@Param("refType") String referenceType, @Param("refId") UUID referenceId);

    @Query("SELECT COUNT(m) FROM ScStockMovement m WHERE m.tenantId = :tenantId"
            + " AND m.referenceType IN ('POS_SALE', 'POS_REFUND', 'POS_VOID')")
    long countPosMovements(@Param("tenantId") UUID tenantId);

    /** The one movement of this type for this document on this inventory row (a unique index allows at most one for POS references). */
    @Query("SELECT m FROM ScStockMovement m WHERE m.tenantId = :tenantId AND m.inventoryId = :inventoryId"
            + " AND m.referenceType = :refType AND m.referenceId = :refId AND m.movementType = :movementType")
    Optional<ScStockMovement> findOneByReference(@Param("tenantId") UUID tenantId, @Param("inventoryId") UUID inventoryId,
                                                 @Param("refType") String referenceType, @Param("refId") UUID referenceId,
                                                 @Param("movementType") String movementType);
}
