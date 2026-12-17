package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosCardAdjustment;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosCardAdjustmentRepository extends JpaRepository<PosCardAdjustment, UUID> {

    /** Locks the request so two people cannot decide it at once. */
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM PosCardAdjustment a WHERE a.tenantId = :tenantId AND a.id = :id")
    Optional<PosCardAdjustment> lockOne(TenantId tenantId, UUID id);

    @Query("SELECT a FROM PosCardAdjustment a WHERE a.tenantId = :tenantId AND a.status = :status ORDER BY a.requestedAt DESC")
    List<PosCardAdjustment> findByStatus(TenantId tenantId, String status, org.springframework.data.domain.Pageable page);

    @Query("SELECT COUNT(a) FROM PosCardAdjustment a WHERE a.tenantId = :tenantId AND a.cardId = :cardId AND a.status = 'PENDING'")
    long countPendingForCard(TenantId tenantId, UUID cardId);
}
