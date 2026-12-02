package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreAssetVersion;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreAssetVersionRepository extends JpaRepository<CreAssetVersion, UUID> {
    List<CreAssetVersion> findByAssetIdOrderByVersionNumberDesc(UUID assetId);

    Optional<CreAssetVersion> findByAssetIdAndVersionNumber(UUID assetId, int versionNumber);
}
