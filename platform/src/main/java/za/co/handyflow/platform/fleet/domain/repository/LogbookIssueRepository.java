package za.co.handyflow.platform.fleet.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.fleet.domain.model.LogbookIssue;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LogbookIssueRepository extends JpaRepository<LogbookIssue, UUID> {
    @Query("SELECT i FROM LogbookIssue i WHERE i.tenantId = :tenantId AND i.vehicleId = :vehicleId ORDER BY i.issuedAt DESC")
    List<LogbookIssue> findByVehicle(TenantId tenantId, UUID vehicleId);

    @Query("SELECT i FROM LogbookIssue i WHERE i.tenantId = :tenantId AND i.vehicleId = :vehicleId AND i.id = :id")
    Optional<LogbookIssue> findOne(TenantId tenantId, UUID vehicleId, UUID id);
}
