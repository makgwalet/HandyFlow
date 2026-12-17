package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.pos.domain.model.PosLoyaltySettings;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

public interface PosLoyaltySettingsRepository extends JpaRepository<PosLoyaltySettings, UUID> {
    default Optional<PosLoyaltySettings> findOne(TenantId tenantId) { return findById(tenantId.getValue()); }
}
