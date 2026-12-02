package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreDeliveryItem;

import java.util.List;
import java.util.UUID;

public interface CreDeliveryItemRepository extends JpaRepository<CreDeliveryItem, UUID> {
    List<CreDeliveryItem> findByPackageIdOrderBySortOrderAsc(UUID packageId);
}
