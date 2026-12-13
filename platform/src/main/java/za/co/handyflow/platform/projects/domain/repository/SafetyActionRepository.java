package za.co.handyflow.platform.projects.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SafetyAction;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SafetyActionRepository extends JpaRepository<SafetyAction, UUID> {

    @Query("SELECT a FROM SafetyAction a WHERE a.incidentId = :incidentId ORDER BY a.createdAt")
    List<SafetyAction> findByIncident(@Param("incidentId") UUID incidentId);

    @Query("SELECT a FROM SafetyAction a WHERE a.incidentId IN :ids")
    List<SafetyAction> findByIncidents(@Param("ids") Collection<UUID> ids);
}
