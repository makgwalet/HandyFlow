package za.co.handyflow.platform.fleet.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.fleet.domain.model.BatteryInstallation;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BatteryInstallationRepository extends JpaRepository<BatteryInstallation, UUID> {

    @Query("SELECT i FROM BatteryInstallation i WHERE i.tenantId = :tenantId AND i.batteryId = :batteryId ORDER BY i.installedAt DESC")
    List<BatteryInstallation> findByBattery(TenantId tenantId, UUID batteryId);

    @Query("SELECT i FROM BatteryInstallation i WHERE i.tenantId = :tenantId AND i.batteryId = :batteryId AND i.removedAt IS NULL")
    Optional<BatteryInstallation> findOpenByBattery(TenantId tenantId, UUID batteryId);

    /** Battery purchase price per vehicle, counted once on the battery's first installation. Rows: [vehicleId, sum]. */
    @Query("SELECT i.vehicleId, COALESCE(SUM(b.purchasePrice), 0) FROM BatteryInstallation i, Battery b " +
            "WHERE b.id = i.batteryId AND i.tenantId = :tenantId AND b.tenantId = :tenantId AND b.purchasePrice IS NOT NULL " +
            "AND i.installedAt >= :from AND i.installedAt < :to " +
            "AND i.installedAt = (SELECT MIN(i2.installedAt) FROM BatteryInstallation i2 WHERE i2.batteryId = i.batteryId) " +
            "GROUP BY i.vehicleId")
    List<Object[]> sumFirstInstallPriceByVehicle(TenantId tenantId, java.time.Instant from, java.time.Instant to);
}
