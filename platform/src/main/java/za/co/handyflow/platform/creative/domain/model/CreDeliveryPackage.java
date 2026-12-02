package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** Final files shared with a client through a link that expires and can be withdrawn. */
@Entity
@Table(name = "cre_delivery_packages")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreDeliveryPackage {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "job_id", nullable = false) private UUID jobId;
    @Column(nullable = false) private String title;
    private String message;
    @Column(nullable = false, updatable = false) private String token;
    @Column(name = "expires_at", nullable = false) private Instant expiresAt;
    @Column(name = "revoked_at") private Instant revokedAt;
    @Column(name = "recipient_name") private String recipientName;
    @Column(name = "recipient_email") private String recipientEmail;
    @Column(name = "sent_at") private Instant sentAt;
    @Column(name = "download_count", nullable = false) private int downloadCount;
    @Column(name = "last_downloaded_at") private Instant lastDownloadedAt;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;

    @Version private Long version;

    public static CreDeliveryPackage create(TenantId tenantId, UUID jobId, String title, String message, String token, Instant expiresAt,
                                            String recipientName, String recipientEmail, UUID createdBy) {
        CreDeliveryPackage p = new CreDeliveryPackage();
        p.tenantId = tenantId;
        p.jobId = jobId;
        p.title = title;
        p.message = message;
        p.token = token;
        p.expiresAt = expiresAt;
        p.recipientName = recipientName;
        p.recipientEmail = recipientEmail;
        p.createdBy = createdBy;
        p.createdAt = Instant.now();
        return p;
    }

    public void revoke() { if (revokedAt == null) revokedAt = Instant.now(); }
    public void extendTo(Instant newExpiry) { this.expiresAt = newExpiry; }
    public void markSent() { this.sentAt = Instant.now(); }
    public void recordDownload() { this.downloadCount = this.downloadCount + 1; this.lastDownloadedAt = Instant.now(); }
}
