package za.co.handyflow.platform.fuel.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.fuel.domain.model.*;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface FuelStockMovementRepository extends JpaRepository<FuelStockMovement, UUID> {

    /**
     * Litres that left each tank in a window, net of reversals (rows: tankId, litres). Counts dispatches, deliveries and transfers out;
     * a reversal that puts litres back cancels the outflow it undid. Receipts, transfers in, opening stock and adjustments are not usage.
     */
    @Query("""
        SELECT m.tankId, COALESCE(-SUM(CASE
            WHEN m.movementType IN (za.co.handyflow.platform.fuel.domain.model.FuelStockMovement.Type.DISPATCH, za.co.handyflow.platform.fuel.domain.model.FuelStockMovement.Type.DELIVERY, za.co.handyflow.platform.fuel.domain.model.FuelStockMovement.Type.TRANSFER_OUT) THEN m.litresDelta
            WHEN m.movementType = za.co.handyflow.platform.fuel.domain.model.FuelStockMovement.Type.REVERSAL AND m.litresDelta > 0 THEN m.litresDelta
            ELSE 0 END), 0)
        FROM FuelStockMovement m
        WHERE m.tenantId = :tenantId AND m.tankId IN :tankIds AND m.createdAt >= :from AND m.createdAt <= :to
        GROUP BY m.tankId
        """)
    List<Object[]> netOutflowByTank(TenantId tenantId, java.util.Collection<UUID> tankIds, Instant from, Instant to);

    /** When each tank first had litres leave it (rows: tankId, instant). Tanks with no outflow are absent. */
    @Query("""
        SELECT m.tankId, MIN(m.createdAt) FROM FuelStockMovement m
        WHERE m.tenantId = :tenantId AND m.tankId IN :tankIds AND m.movementType IN (za.co.handyflow.platform.fuel.domain.model.FuelStockMovement.Type.DISPATCH, za.co.handyflow.platform.fuel.domain.model.FuelStockMovement.Type.DELIVERY, za.co.handyflow.platform.fuel.domain.model.FuelStockMovement.Type.TRANSFER_OUT)
        GROUP BY m.tankId
        """)
    List<Object[]> firstOutflowByTank(TenantId tenantId, java.util.Collection<UUID> tankIds);

    @Query("SELECT m FROM FuelStockMovement m WHERE m.tenantId = :tenantId AND m.tankId = :tankId ORDER BY m.createdAt DESC")
    Page<FuelStockMovement> findByTank(TenantId tenantId, UUID tankId, Pageable pageable);

    @Query("SELECT m FROM FuelStockMovement m WHERE m.tenantId = :tenantId ORDER BY m.createdAt DESC")
    Page<FuelStockMovement> findAllForTenant(TenantId tenantId, Pageable pageable);

    @Query("SELECT m FROM FuelStockMovement m WHERE m.tenantId = :tenantId AND m.tankId IN :tankIds ORDER BY m.createdAt DESC")
    Page<FuelStockMovement> findByTanks(TenantId tenantId, java.util.Collection<UUID> tankIds, Pageable pageable);

    /** Movements after {@code after} up to and including {@code upTo}, oldest first. */
    @Query("SELECT m FROM FuelStockMovement m WHERE m.tenantId = :tenantId AND m.tankId = :tankId AND m.createdAt > :after AND m.createdAt <= :upTo ORDER BY m.createdAt")
    List<FuelStockMovement> findByTankBetween(TenantId tenantId, UUID tankId, java.time.Instant after, java.time.Instant upTo);

    @Query("SELECT COALESCE(SUM(m.litresDelta), 0) FROM FuelStockMovement m WHERE m.tenantId = :tenantId AND m.tankId = :tankId")
    BigDecimal sumForTank(TenantId tenantId, UUID tankId);

    /** Sum of the DISPATCH movements a source (for example a forecourt shift) posted on a tank. Negative when fuel left; null when none. */
    @Query("SELECT SUM(m.litresDelta) FROM FuelStockMovement m WHERE m.tenantId = :tenantId AND m.tankId = :tankId AND m.sourceType = :sourceType AND m.sourceId = :sourceId AND m.movementType = za.co.handyflow.platform.fuel.domain.model.FuelStockMovement.Type.DISPATCH")
    BigDecimal sumDispatchBySource(TenantId tenantId, UUID tankId, String sourceType, UUID sourceId);

    /** Net litres posted to a tank after a moment (negative when more left than arrived). Zero when nothing was posted. */
    @Query("SELECT COALESCE(SUM(m.litresDelta), 0) FROM FuelStockMovement m WHERE m.tenantId = :tenantId AND m.tankId = :tankId AND m.createdAt > :after")
    BigDecimal sumAfter(TenantId tenantId, UUID tankId, Instant after);
}
