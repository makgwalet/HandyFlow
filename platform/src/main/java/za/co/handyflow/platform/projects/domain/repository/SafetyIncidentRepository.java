package za.co.handyflow.platform.projects.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SafetyIncident;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SafetyIncidentRepository extends JpaRepository<SafetyIncident, UUID> {

    @Query("SELECT i FROM SafetyIncident i WHERE i.tenantId = :tenantId AND i.projectId = :projectId ORDER BY i.occurredOn DESC, i.incidentNumber DESC")
    List<SafetyIncident> findByProject(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId);

    @Query("SELECT i FROM SafetyIncident i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<SafetyIncident> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM SafetyIncident i WHERE i.tenantId = :tenantId AND i.id = :id")
    Optional<SafetyIncident> findByTenantAndIdForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT COALESCE(MAX(i.incidentNumber), 0) FROM SafetyIncident i WHERE i.projectId = :projectId")
    int maxNumber(@Param("projectId") UUID projectId);
}
