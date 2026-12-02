package za.co.handyflow.platform.creative.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.handyflow.platform.creative.domain.model.CreTemplateItem;

import java.util.List;
import java.util.UUID;

public interface CreTemplateItemRepository extends JpaRepository<CreTemplateItem, UUID> {
    List<CreTemplateItem> findByTemplateIdOrderBySortOrderAsc(UUID templateId);

    void deleteByTemplateId(UUID templateId);
}
