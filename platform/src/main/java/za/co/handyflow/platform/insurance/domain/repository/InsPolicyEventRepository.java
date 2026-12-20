package za.co.handyflow.platform.insurance.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.insurance.domain.model.InsPolicyEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

public interface InsPolicyEventRepository extends JpaRepository<InsPolicyEvent, UUID> {
    @Query("SELECT e FROM InsPolicyEvent e WHERE e.tenantId = :tenantId AND e.policyId = :policyId ORDER BY e.createdAt DESC")
    List<InsPolicyEvent> findForPolicy(@Param("tenantId") TenantId tenantId, @Param("policyId") UUID policyId);
}
