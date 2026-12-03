package za.co.handyflow.platform.internalaudit.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.internalaudit.domain.model.AuditUniverseEntry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuditUniverseEntryRepository extends JpaRepository<AuditUniverseEntry, UUID> {

    @Query("SELECT e FROM AuditUniverseEntry e WHERE e.tenantId = :tenantId AND e.id = :id")
    Optional<AuditUniverseEntry> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT e FROM AuditUniverseEntry e WHERE e.tenantId = :tenantId AND e.active = true ORDER BY e.name")
    List<AuditUniverseEntry> findAllActive(@Param("tenantId") UUID tenantId);

    /** Companies that use internal audit at all, for the nightly monitoring run. */
    @Query("SELECT DISTINCT e.tenantId FROM AuditUniverseEntry e")
    List<UUID> findTenantIdsWithAudit();

    @Query("SELECT COUNT(e) > 0 FROM AuditUniverseEntry e WHERE e.tenantId = :tenantId AND e.parentId = :parentId AND e.active = true")
    boolean hasActiveChild(@Param("tenantId") UUID tenantId, @Param("parentId") UUID parentId);
}
