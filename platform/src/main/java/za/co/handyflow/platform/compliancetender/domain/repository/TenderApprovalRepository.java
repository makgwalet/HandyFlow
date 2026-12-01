package za.co.handyflow.platform.compliancetender.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.compliancetender.domain.model.TenderApproval;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

public interface TenderApprovalRepository extends JpaRepository<TenderApproval, UUID> {

    /** Every decision on the tender, newest first: the approval history. */
    @Query("SELECT a FROM TenderApproval a WHERE a.tenantId.value = :#{#tenantId.value} AND a.tenderId = :tenderId ORDER BY a.decidedAt DESC, a.createdAt DESC")
    List<TenderApproval> findByTender(@Param("tenantId") TenantId tenantId, @Param("tenderId") UUID tenderId);
}
