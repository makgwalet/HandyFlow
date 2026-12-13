package za.co.handyflow.platform.projects.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SubcontractClaim;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubcontractClaimRepository extends JpaRepository<SubcontractClaim, UUID> {

    @Query("SELECT c FROM SubcontractClaim c WHERE c.tenantId = :tenantId AND c.projectId = :projectId ORDER BY c.orderId, c.claimNumber")
    List<SubcontractClaim> findByProject(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId);

    @Query("SELECT c FROM SubcontractClaim c WHERE c.orderId = :orderId ORDER BY c.claimNumber")
    List<SubcontractClaim> findByOrder(@Param("orderId") UUID orderId);

    @Query("SELECT c FROM SubcontractClaim c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<SubcontractClaim> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM SubcontractClaim c WHERE c.tenantId = :tenantId AND c.id = :id")
    Optional<SubcontractClaim> findByTenantAndIdForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT COALESCE(MAX(c.claimNumber), 0) FROM SubcontractClaim c WHERE c.orderId = :orderId")
    int maxNumber(@Param("orderId") UUID orderId);

    /** What has been billed on an order so far, ex VAT (the amount due of each billed claim). */
    @Query("SELECT COALESCE(SUM(c.due), 0) FROM SubcontractClaim c WHERE c.orderId = :orderId AND c.status = 'BILLED'")
    BigDecimal sumBilledDue(@Param("orderId") UUID orderId);
}
