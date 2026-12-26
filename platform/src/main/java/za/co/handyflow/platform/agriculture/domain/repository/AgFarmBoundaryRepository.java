package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgFarmBoundary;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface AgFarmBoundaryRepository extends JpaRepository<AgFarmBoundary, UUID> {

    @Query("SELECT b FROM AgFarmBoundary b WHERE b.tenantId = :tenantId AND b.farmId = :farmId")
    Optional<AgFarmBoundary> findByTenantAndFarm(TenantId tenantId, UUID farmId);
}
