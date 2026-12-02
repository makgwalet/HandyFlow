package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** A supporting document for a freelancer, such as their invoice or timesheet. The file is in the file store. */
@Entity
@Table(name = "cre_freelancer_documents")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreFreelancerDocument {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false, updatable = false))
    private TenantId tenantId;

    @Column(name = "freelancer_id", nullable = false, updatable = false) private UUID freelancerId;
    @Column(name = "file_name", nullable = false, updatable = false) private String fileName;
    @Column(name = "storage_key", nullable = false, updatable = false) private String storageKey;
    @Column(name = "file_size", nullable = false, updatable = false) private long fileSize;
    @Column(updatable = false) private String checksum;
    @Column(name = "uploaded_by", updatable = false) private UUID uploadedBy;
    @Column(name = "uploaded_at", updatable = false) private Instant uploadedAt;

    public static CreFreelancerDocument create(TenantId tenantId, UUID freelancerId, String fileName, String storageKey, long fileSize, String checksum, UUID uploadedBy) {
        CreFreelancerDocument d = new CreFreelancerDocument();
        d.tenantId = tenantId;
        d.freelancerId = freelancerId;
        d.fileName = fileName;
        d.storageKey = storageKey;
        d.fileSize = fileSize;
        d.checksum = checksum;
        d.uploadedBy = uploadedBy;
        d.uploadedAt = Instant.now();
        return d;
    }
}
