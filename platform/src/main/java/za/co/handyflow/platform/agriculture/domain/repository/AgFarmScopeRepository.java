package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgFarmScope;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface AgFarmScopeRepository extends JpaRepository<AgFarmScope, UUID> {

    @Query("SELECT s FROM AgFarmScope s WHERE s.tenantId = :tenantId AND s.userId = :userId")
    Optional<AgFarmScope> findForUser(TenantId tenantId, UUID userId);
}
