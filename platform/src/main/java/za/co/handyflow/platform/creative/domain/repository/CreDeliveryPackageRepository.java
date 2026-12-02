package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreDeliveryPackage;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CreDeliveryPackageRepository extends JpaRepository<CreDeliveryPackage, UUID> {
    List<CreDeliveryPackage> findByJobIdOrderByCreatedAtDesc(UUID jobId);

    Optional<CreDeliveryPackage> findByToken(String token);
}
