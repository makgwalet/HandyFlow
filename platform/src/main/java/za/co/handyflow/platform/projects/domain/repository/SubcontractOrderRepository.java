package za.co.handyflow.platform.projects.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.projects.domain.model.SubcontractOrder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubcontractOrderRepository extends JpaRepository<SubcontractOrder, UUID> {

    @Query("SELECT o FROM SubcontractOrder o WHERE o.tenantId = :tenantId AND o.projectId = :projectId ORDER BY o.orderNumber")
    List<SubcontractOrder> findByProject(@Param("tenantId") UUID tenantId, @Param("projectId") UUID projectId);

    @Query("SELECT o FROM SubcontractOrder o WHERE o.tenantId = :tenantId AND o.id = :id")
    Optional<SubcontractOrder> findByTenantAndId(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Locked until the transaction ends, so two people issuing or cancelling at once are serialised. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM SubcontractOrder o WHERE o.tenantId = :tenantId AND o.id = :id")
    Optional<SubcontractOrder> findByTenantAndIdForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query("SELECT COALESCE(MAX(o.orderNumber), 0) FROM SubcontractOrder o WHERE o.projectId = :projectId")
    int maxNumber(@Param("projectId") UUID projectId);

    @Query("SELECT COUNT(o) > 0 FROM SubcontractOrder o WHERE o.packageId = :packageId AND o.status <> 'CANCELLED'")
    boolean anyLiveForPackage(@Param("packageId") UUID packageId);
}
