package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosCardSettings;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;

public interface PosCardSettingsRepository extends JpaRepository<PosCardSettings, java.util.UUID> {
    default Optional<PosCardSettings> findOne(TenantId tenantId) { return findById(tenantId.getValue()); }
}
