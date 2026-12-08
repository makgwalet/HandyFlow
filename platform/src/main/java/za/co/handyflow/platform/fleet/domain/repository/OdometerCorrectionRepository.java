package za.co.handyflow.platform.fleet.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.fleet.domain.model.OdometerCorrection;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

public interface OdometerCorrectionRepository extends JpaRepository<OdometerCorrection, UUID> {
    @Query("SELECT c FROM OdometerCorrection c WHERE c.tenantId = :tenantId AND c.vehicleId = :vehicleId ORDER BY c.correctedAt DESC")
    List<OdometerCorrection> findByVehicle(TenantId tenantId, UUID vehicleId);
}
