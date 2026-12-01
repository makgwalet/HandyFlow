package za.co.handyflow.platform.complianceservices.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderApproval;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

public interface ClientTenderApprovalRepository extends JpaRepository<ClientTenderApproval, UUID> {

    /** Every decision on the tender, newest first: the approval history. */
    @Query("SELECT a FROM ClientTenderApproval a WHERE a.tenantId.value = :#{#tenantId.value} AND a.clientTenderId = :tenderId ORDER BY a.decidedAt DESC, a.createdAt DESC")
    List<ClientTenderApproval> findByTender(@Param("tenantId") TenantId tenantId, @Param("tenderId") UUID tenderId);
}
