package za.co.handyflow.platform.catalogue.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItemPack;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CatalogueItemPackRepository extends JpaRepository<CatalogueItemPack, UUID> {

    @Query("SELECT p FROM CatalogueItemPack p WHERE p.tenantId = :tenantId AND p.itemId = :itemId ORDER BY p.quantity, p.name")
    List<CatalogueItemPack> forItem(TenantId tenantId, UUID itemId);

    @Query("SELECT p FROM CatalogueItemPack p WHERE p.tenantId = :tenantId AND p.id = :id AND p.itemId = :itemId")
    Optional<CatalogueItemPack> findOne(TenantId tenantId, UUID itemId, UUID id);
}
