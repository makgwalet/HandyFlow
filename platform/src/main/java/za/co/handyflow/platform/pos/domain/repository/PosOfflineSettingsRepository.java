package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.pos.domain.model.PosOfflineSettings;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface PosOfflineSettingsRepository extends JpaRepository<PosOfflineSettings, UUID> {
    default Optional<PosOfflineSettings> findOne(TenantId tenantId) { return findById(tenantId.getValue()); }
}
