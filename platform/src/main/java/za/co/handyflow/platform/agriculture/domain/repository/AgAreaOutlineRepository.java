package za.co.handyflow.platform.agriculture.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.agriculture.domain.model.AgAreaOutline;
import za.co.handyflow.platform.agriculture.domain.model.AgProductionArea;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgAreaOutlineRepository extends JpaRepository<AgAreaOutline, UUID> {

    @Query("SELECT o FROM AgAreaOutline o WHERE o.tenantId = :tenantId AND o.areaId = :areaId")
    Optional<AgAreaOutline> findByTenantAndArea(TenantId tenantId, UUID areaId);

    /** Outlines of the farm's areas that still exist (a deleted area's outline is left out). */
    @Query("SELECT o FROM AgAreaOutline o WHERE o.tenantId = :tenantId AND o.farmId = :farmId AND o.areaId IN "
            + "(SELECT a.id FROM AgProductionArea a WHERE a.tenantId = :tenantId AND a.farmId = :farmId AND a.deletedAt IS NULL) "
            + "ORDER BY o.areaId")
    List<AgAreaOutline> findForFarm(TenantId tenantId, UUID farmId);

    /** The farm's areas that have an outline, for their names and typed sizes. */
    @Query("SELECT a FROM AgProductionArea a WHERE a.tenantId = :tenantId AND a.farmId = :farmId AND a.deletedAt IS NULL AND a.id IN "
            + "(SELECT o.areaId FROM AgAreaOutline o WHERE o.tenantId = :tenantId AND o.farmId = :farmId) ORDER BY a.name, a.id")
    List<AgProductionArea> areasWithOutline(TenantId tenantId, UUID farmId);
}
