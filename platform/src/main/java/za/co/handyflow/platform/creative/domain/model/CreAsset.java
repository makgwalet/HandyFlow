package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** A named piece of creative work in the library. Its files live in numbered versions that are never changed. */
@Entity
@Table(name = "cre_assets")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreAsset {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(nullable = false) private String name;
    private String description;
    @Column(nullable = false) private String kind;
    /** Comma-separated, already normalised by CreAssetRules. */
    private String tags;
    @Column(name = "job_id") private UUID jobId;
    @Column(name = "customer_id") private UUID customerId;
    @Column(name = "current_version", nullable = false) private int currentVersion = 1;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;
    @Column(name = "deleted_at") private Instant deletedAt;

    @Version private Long version;

    public static CreAsset create(TenantId tenantId, String name, String description, String kind, String tags, UUID jobId, UUID customerId, UUID createdBy) {
        CreAsset a = new CreAsset();
        a.tenantId = tenantId;
        a.name = name;
        a.description = description;
        a.kind = kind;
        a.tags = tags;
        a.jobId = jobId;
        a.customerId = customerId;
        a.createdBy = createdBy;
        a.createdAt = Instant.now();
        a.updatedAt = a.createdAt;
        return a;
    }

    public void update(String name, String description, String tags, UUID jobId, UUID customerId) {
        this.name = name;
        this.description = description;
        this.tags = tags;
        this.jobId = jobId;
        this.customerId = customerId;
        this.updatedAt = Instant.now();
    }

    /** Moves to the next version number and returns it. */
    public int nextVersion() {
        this.currentVersion = this.currentVersion + 1;
        this.updatedAt = Instant.now();
        return this.currentVersion;
    }

    public void markDeleted() { this.deletedAt = Instant.now(); this.updatedAt = this.deletedAt; }
}
