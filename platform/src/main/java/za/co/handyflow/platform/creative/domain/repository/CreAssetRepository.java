package za.co.handyflow.platform.creative.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import za.co.handyflow.platform.creative.domain.model.CreAsset;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreAssetRepository extends JpaRepository<CreAsset, UUID> {
    List<CreAsset> findByTenantIdAndDeletedAtIsNullOrderByUpdatedAtDesc(TenantId tenantId, Pageable page);

    Optional<CreAsset> findByIdAndTenantIdAndDeletedAtIsNull(UUID id, TenantId tenantId);

    /** Takes a row lock so two uploads to one asset cannot both pick the same version number. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<CreAsset> findWithLockByIdAndTenantIdAndDeletedAtIsNull(UUID id, TenantId tenantId);
}
