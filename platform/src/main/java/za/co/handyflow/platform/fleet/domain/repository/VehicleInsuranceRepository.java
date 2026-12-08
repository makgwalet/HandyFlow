package za.co.handyflow.platform.fleet.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.fleet.domain.model.VehicleInsurance;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface VehicleInsuranceRepository extends JpaRepository<VehicleInsurance, UUID> {

    Optional<VehicleInsurance> findByTenantIdAndVehicleId(TenantId tenantId, UUID vehicleId);

    /** Policies with a premium that overlap [from, to]; the premium is spread over the policy's days in Java. */
    @org.springframework.data.jpa.repository.Query("SELECT i FROM VehicleInsurance i WHERE i.tenantId = :tenantId " +
            "AND i.premium IS NOT NULL AND i.policyStart <= :to AND i.policyExpiry >= :from")
    java.util.List<VehicleInsurance> findOverlapping(TenantId tenantId, java.time.LocalDate from, java.time.LocalDate to);
}
