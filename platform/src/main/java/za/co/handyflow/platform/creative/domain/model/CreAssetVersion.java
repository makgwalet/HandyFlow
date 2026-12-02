package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** One file of an asset. Immutable: there is no way to change it after it is created, a changed file is a new version. */
@Entity
@Table(name = "cre_asset_versions")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreAssetVersion {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false, updatable = false))
    private TenantId tenantId;

    @Column(name = "asset_id", nullable = false, updatable = false) private UUID assetId;
    @Column(name = "version_number", nullable = false, updatable = false) private int versionNumber;
    @Column(name = "storage_key", nullable = false, updatable = false) private String storageKey;
    @Column(nullable = false, updatable = false) private String checksum;
    @Column(name = "file_name", nullable = false, updatable = false) private String fileName;
    @Column(name = "content_type", nullable = false, updatable = false) private String contentType;
    @Column(name = "file_size", nullable = false, updatable = false) private long fileSize;
    @Column(updatable = false) private String note;
    @Column(name = "uploaded_by", updatable = false) private UUID uploadedBy;
    @Column(name = "created_at", updatable = false) private Instant createdAt;

    public static CreAssetVersion create(TenantId tenantId, UUID assetId, int versionNumber, String storageKey, String checksum, String fileName,
                                         String contentType, long fileSize, String note, UUID uploadedBy) {
        CreAssetVersion v = new CreAssetVersion();
        v.tenantId = tenantId;
        v.assetId = assetId;
        v.versionNumber = versionNumber;
        v.storageKey = storageKey;
        v.checksum = checksum;
        v.fileName = fileName;
        v.contentType = contentType;
        v.fileSize = fileSize;
        v.note = note;
        v.uploadedBy = uploadedBy;
        v.createdAt = Instant.now();
        return v;
    }
}
