package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** A job's client link. Read-only by default; approving or asking for changes from the page is a switch the company turns on. */
@Entity
@Table(name = "cre_job_portals")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreJobPortal {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false, updatable = false))
    private TenantId tenantId;

    @Column(name = "job_id", nullable = false, updatable = false) private UUID jobId;
    @Column(nullable = false, unique = true, updatable = false, length = 64) private String token;
    @Column(name = "expires_at", nullable = false) private Instant expiresAt;
    @Column(name = "revoked_at") private Instant revokedAt;
    @Column(name = "allow_actions", nullable = false) private boolean allowActions;
    @Column(name = "show_comments", nullable = false) private boolean showComments;
    @Column(name = "view_count", nullable = false) private int viewCount;
    @Column(name = "last_viewed_at") private Instant lastViewedAt;
    @Column(name = "created_by", updatable = false) private UUID createdBy;
    @Column(name = "created_at", updatable = false) private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreJobPortal create(TenantId tenantId, UUID jobId, String token, Instant expiresAt, boolean allowActions, boolean showComments, UUID createdBy) {
        CreJobPortal p = new CreJobPortal();
        p.tenantId = tenantId;
        p.jobId = jobId;
        p.token = token;
        p.expiresAt = expiresAt;
        p.allowActions = allowActions;
        p.showComments = showComments;
        p.createdBy = createdBy;
        p.createdAt = Instant.now();
        p.updatedAt = p.createdAt;
        return p;
    }

    public void revoke() {
        if (revokedAt == null) revokedAt = Instant.now();
        updatedAt = Instant.now();
    }

    public void update(boolean allowActions, boolean showComments, Instant newExpiry) {
        this.allowActions = allowActions;
        this.showComments = showComments;
        if (newExpiry != null) this.expiresAt = newExpiry;
        this.updatedAt = Instant.now();
    }

    public void recordView() {
        viewCount++;
        lastViewedAt = Instant.now();
    }
}
