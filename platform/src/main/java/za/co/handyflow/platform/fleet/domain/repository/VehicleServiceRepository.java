// fleet/domain/repository/VehicleServiceRepository.java

package za.co.handyflow.platform.fleet.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.fleet.domain.model.VehicleService;

import java.math.BigDecimal;
import java.util.UUID;

public interface VehicleServiceRepository extends JpaRepository<VehicleService, UUID> {

    @Query("SELECT s FROM VehicleService s WHERE s.vehicleId = :vehicleId AND s.deletedAt IS NULL ORDER BY s.serviceDate DESC")
    Page<VehicleService> findByVehicle(UUID vehicleId, Pageable pageable);

    // NEW: backs the cost-per-km feature — COALESCE so a vehicle with zero
    // service records returns 0, not null, keeping the arithmetic in
    // FleetCostService simple (no separate null-check per vehicle).
    @Query("SELECT COALESCE(SUM(s.cost), 0) FROM VehicleService s WHERE s.vehicleId = :vehicleId AND s.deletedAt IS NULL")
    BigDecimal sumCostByVehicle(UUID vehicleId);

    /** Service and workshop spend per vehicle in [from, to] — one grouped query for the whole tenant. Rows: [vehicleId, sum]. */
    @Query("SELECT s.vehicleId, COALESCE(SUM(s.cost), 0) FROM VehicleService s WHERE s.tenantId = :tenantId " +
            "AND s.deletedAt IS NULL AND s.serviceDate >= :from AND s.serviceDate <= :to GROUP BY s.vehicleId")
    java.util.List<Object[]> sumCostByVehicleInRange(za.co.handyflow.platform.shared.TenantId tenantId,
                                                     java.time.LocalDate from, java.time.LocalDate to);
}
