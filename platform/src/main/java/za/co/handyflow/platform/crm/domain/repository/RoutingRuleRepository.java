package za.co.handyflow.platform.crm.domain.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.crm.domain.model.RoutingRule;
import za.co.handyflow.platform.shared.TenantId;

public interface RoutingRuleRepository extends JpaRepository<RoutingRule, UUID> {
    @Query("SELECT r FROM RoutingRule r WHERE r.tenantId = :tenantId AND r.deletedAt IS NULL ORDER BY r.position, r.id")
    List<RoutingRule> findAllActive(@Param("tenantId") TenantId tenantId);

    @Query("SELECT r FROM RoutingRule r WHERE r.tenantId = :tenantId AND r.deletedAt IS NULL AND r.id = :id")
    Optional<RoutingRule> findActiveById(@Param("tenantId") TenantId tenantId, @Param("id") UUID id);

    /**
     * The same rules, locked for this transaction. Handing out the next person in a round robin reads the position and writes it back,
     * so two leads arriving together would both get the same person (and one move would be lost) without the lock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RoutingRule r WHERE r.tenantId = :tenantId AND r.deletedAt IS NULL ORDER BY r.position, r.id")
    List<RoutingRule> findAllActiveForUpdate(@Param("tenantId") TenantId tenantId);
}
