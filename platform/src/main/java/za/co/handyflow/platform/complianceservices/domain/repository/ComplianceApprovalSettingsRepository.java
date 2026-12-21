package za.co.handyflow.platform.complianceservices.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceApprovalSettings;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface ComplianceApprovalSettingsRepository extends JpaRepository<ComplianceApprovalSettings, UUID> {
    @Query("SELECT s FROM ComplianceApprovalSettings s WHERE s.tenantId.value = :#{#tenantId.value}")
    Optional<ComplianceApprovalSettings> findOne(@Param("tenantId") TenantId tenantId);
}
