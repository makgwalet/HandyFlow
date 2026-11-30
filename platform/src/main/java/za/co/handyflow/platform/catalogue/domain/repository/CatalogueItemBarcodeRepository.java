package za.co.handyflow.platform.catalogue.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.catalogue.domain.model.CatalogueItemBarcode;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CatalogueItemBarcodeRepository extends JpaRepository<CatalogueItemBarcode, UUID> {

    @Query("SELECT b FROM CatalogueItemBarcode b WHERE b.tenantId = :tenantId AND b.itemId = :itemId ORDER BY b.createdAt")
    List<CatalogueItemBarcode> forItem(TenantId tenantId, UUID itemId);

    @Query("SELECT b FROM CatalogueItemBarcode b WHERE b.tenantId = :tenantId AND b.id = :id AND b.itemId = :itemId")
    Optional<CatalogueItemBarcode> findOne(TenantId tenantId, UUID itemId, UUID id);

    @Query("SELECT COUNT(b) > 0 FROM CatalogueItemBarcode b, CatalogueItem i WHERE b.tenantId = :tenantId AND i.id = b.itemId AND i.deletedAt IS NULL "
            + "AND LOWER(b.barcode) = LOWER(:barcode) AND b.itemId <> :excludeItemId")
    boolean usedByAnotherItem(TenantId tenantId, String barcode, UUID excludeItemId);

    @Query("SELECT COUNT(b) FROM CatalogueItemBarcode b WHERE b.tenantId = :tenantId AND b.itemId = :itemId")
    long countForItem(TenantId tenantId, UUID itemId);
}
