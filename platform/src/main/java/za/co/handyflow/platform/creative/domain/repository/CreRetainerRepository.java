package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreRetainer;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreRetainerRepository extends JpaRepository<CreRetainer, UUID> {
    List<CreRetainer> findByTenantIdOrderByCreatedAtDesc(TenantId tenantId);

    Optional<CreRetainer> findByIdAndTenantId(UUID id, TenantId tenantId);
}
