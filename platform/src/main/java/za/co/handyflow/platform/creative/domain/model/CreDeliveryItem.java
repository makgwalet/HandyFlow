package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** One file in a package, pinned as it was when the package was made. Never changed. */
@Entity
@Table(name = "cre_delivery_items")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreDeliveryItem {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false, updatable = false))
    private TenantId tenantId;

    @Column(name = "package_id", nullable = false, updatable = false) private UUID packageId;
    @Column(name = "deliverable_id", updatable = false) private UUID deliverableId;
    @Column(name = "asset_id", updatable = false) private UUID assetId;
    @Column(name = "asset_version", updatable = false) private Integer assetVersion;
    @Column(name = "storage_key", nullable = false, updatable = false) private String storageKey;
    @Column(name = "file_name", nullable = false, updatable = false) private String fileName;
    @Column(name = "file_size", nullable = false, updatable = false) private long fileSize;
    @Column(updatable = false) private String checksum;
    @Column(name = "sort_order", nullable = false, updatable = false) private int sortOrder;

    public static CreDeliveryItem ofDeliverable(TenantId tenantId, UUID packageId, UUID deliverableId, String storageKey, String fileName, long fileSize, String checksum, int sortOrder) {
        CreDeliveryItem i = base(tenantId, packageId, storageKey, fileName, fileSize, checksum, sortOrder);
        i.deliverableId = deliverableId;
        return i;
    }

    public static CreDeliveryItem ofAsset(TenantId tenantId, UUID packageId, UUID assetId, int assetVersion, String storageKey, String fileName, long fileSize, String checksum, int sortOrder) {
        CreDeliveryItem i = base(tenantId, packageId, storageKey, fileName, fileSize, checksum, sortOrder);
        i.assetId = assetId;
        i.assetVersion = assetVersion;
        return i;
    }

    private static CreDeliveryItem base(TenantId tenantId, UUID packageId, String storageKey, String fileName, long fileSize, String checksum, int sortOrder) {
        CreDeliveryItem i = new CreDeliveryItem();
        i.tenantId = tenantId;
        i.packageId = packageId;
        i.storageKey = storageKey;
        i.fileName = fileName;
        i.fileSize = fileSize;
        i.checksum = checksum;
        i.sortOrder = sortOrder;
        return i;
    }
}
