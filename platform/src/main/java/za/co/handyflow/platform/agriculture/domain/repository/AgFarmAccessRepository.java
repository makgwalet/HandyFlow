package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgFarmAccess;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

public interface AgFarmAccessRepository extends JpaRepository<AgFarmAccess, UUID> {

    @Query("SELECT a.farmId FROM AgFarmAccess a WHERE a.tenantId = :tenantId AND a.userId = :userId")
    List<UUID> findFarmIdsForUser(TenantId tenantId, UUID userId);

    @Modifying
    @Query("DELETE FROM AgFarmAccess a WHERE a.tenantId = :tenantId AND a.userId = :userId")
    void deleteForUser(TenantId tenantId, UUID userId);
}
