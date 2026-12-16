package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosCashMovement;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosCashMovementRepository extends JpaRepository<PosCashMovement, UUID> {

    @Query("SELECT m FROM PosCashMovement m WHERE m.tenantId = :tenantId AND m.sessionId = :sessionId ORDER BY m.createdAt, m.id")
    List<PosCashMovement> findBySession(TenantId tenantId, UUID sessionId);

    @Query("SELECT m FROM PosCashMovement m WHERE m.tenantId = :tenantId AND m.sessionId = :sessionId AND m.clientKey = :key")
    Optional<PosCashMovement> findByKey(TenantId tenantId, UUID sessionId, String key);

    /** Cash in less cash out for the session: paid-ins add, drops and paid-outs take away. */
    @Query("SELECT COALESCE(SUM(CASE WHEN m.movementType = 'PAID_IN' THEN m.amount ELSE -m.amount END), 0) "
            + "FROM PosCashMovement m WHERE m.tenantId = :tenantId AND m.sessionId = :sessionId")
    BigDecimal netBySession(TenantId tenantId, UUID sessionId);
}
