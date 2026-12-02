package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreJobTemplate;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreJobTemplateRepository extends JpaRepository<CreJobTemplate, UUID> {
    List<CreJobTemplate> findByTenantIdOrderByNameAsc(TenantId tenantId);

    Optional<CreJobTemplate> findByIdAndTenantId(UUID id, TenantId tenantId);

    long countByTenantId(TenantId tenantId);
}
