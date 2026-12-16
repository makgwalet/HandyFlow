package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosTill;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosTillRepository extends JpaRepository<PosTill, UUID> {

    @Query("SELECT t FROM PosTill t WHERE t.tenantId = :tenantId ORDER BY t.code")
    List<PosTill> findAllForTenant(TenantId tenantId);

    Optional<PosTill> findByIdAndTenantId(UUID id, TenantId tenantId);

    @Query("SELECT COUNT(t) FROM PosTill t WHERE t.tenantId = :tenantId AND t.active = true")
    long countActive(TenantId tenantId);

    @Query("SELECT COUNT(t) > 0 FROM PosTill t WHERE t.tenantId = :tenantId AND t.code = :code")
    boolean codeExists(TenantId tenantId, String code);
}
