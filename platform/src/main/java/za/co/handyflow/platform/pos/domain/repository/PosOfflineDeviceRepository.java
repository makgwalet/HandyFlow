package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosOfflineDevice;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosOfflineDeviceRepository extends JpaRepository<PosOfflineDevice, UUID> {

    @Query("SELECT d FROM PosOfflineDevice d WHERE d.tenantId = :tenantId ORDER BY d.code")
    List<PosOfflineDevice> findAllForTenant(TenantId tenantId);

    Optional<PosOfflineDevice> findByIdAndTenantId(UUID id, TenantId tenantId);

    Optional<PosOfflineDevice> findByTenantIdAndClientDeviceId(TenantId tenantId, String clientDeviceId);

    @Query("SELECT COUNT(d) > 0 FROM PosOfflineDevice d WHERE d.tenantId = :tenantId AND d.code = :code")
    boolean codeExists(TenantId tenantId, String code);
}
