package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** An uploaded SARS acknowledgement, proof of payment or other document for a filing. Kept; never replaced or removed. */
@Entity
@Table(name = "pay_sars_evidence_files")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaySarsEvidenceFile {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "deadline_id", nullable = false) private UUID deadlineId;
    @Column(name = "kind", nullable = false) private String kind;
    @Column(name = "file_name", nullable = false) private String fileName;
    @Column(name = "content_type") private String contentType;
    @Column(name = "size_bytes", nullable = false) private long sizeBytes;
    @Column(name = "storage_key", nullable = false) private String storageKey;
    @Column(name = "uploaded_by") private UUID uploadedBy;
    @Column(name = "uploaded_at", nullable = false) private Instant uploadedAt = Instant.now();

    public static PaySarsEvidenceFile of(UUID tenantId, UUID deadlineId, String kind, String name, String contentType, long size, String key, UUID by) {
        PaySarsEvidenceFile f = new PaySarsEvidenceFile();
        f.tenantId = tenantId; f.deadlineId = deadlineId; f.kind = kind; f.fileName = name; f.contentType = contentType;
        f.sizeBytes = size; f.storageKey = key; f.uploadedBy = by;
        return f;
    }
}
