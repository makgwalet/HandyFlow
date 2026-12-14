package za.co.handyflow.platform.contracting.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** One numbered snapshot of a contract's body. Never changed after it is written. */
@Entity
@Table(name = "contract_versions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ContractVersion {
    @Id private UUID id;
    @Column(name = "tenant_id") private UUID tenantId;
    @Column(name = "contract_id") private UUID contractId;
    @Column(name = "version_no") private int versionNo;
    @Column(columnDefinition = "TEXT") private String body;
    private String source;
    private String note;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "prev_hash") private String prevHash;
    @Column(name = "content_hash") private String contentHash;

    public static ContractVersion of(UUID tenantId, UUID contractId, int versionNo, String body, String source, String note, UUID by) {
        return of(tenantId, contractId, versionNo, body, source, note, by, null);
    }

    /** Also fingerprints the version, chained to {@code prevHash} (the fingerprint of the version before it, or null for the first). */
    public static ContractVersion of(UUID tenantId, UUID contractId, int versionNo, String body, String source, String note, UUID by, String prevHash) {
        ContractVersion v = new ContractVersion();
        v.id = UUID.randomUUID();
        v.tenantId = tenantId;
        v.contractId = contractId;
        v.versionNo = versionNo;
        v.body = body == null ? "" : body;
        v.source = source;
        v.note = note;
        v.createdBy = by;
        v.createdAt = Instant.now();
        v.prevHash = prevHash;
        v.contentHash = VersionChain.hash(prevHash, contractId, versionNo, v.body, source);
        return v;
    }
}
