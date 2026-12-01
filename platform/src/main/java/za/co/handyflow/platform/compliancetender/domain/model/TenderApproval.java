package za.co.handyflow.platform.compliancetender.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/**
 * One approval decision on a tender: pricing, technical response or final package. The row is the record of what was approved ({@code subjectVersion}) and
 * by whom. It is never edited except to say it no longer applies ({@link #invalidate}) or has been replaced ({@link #supersede}); the table is the history.
 */
@Entity
@Table(name = "tender_approvals")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TenderApproval {

    public static final String APPROVED = "APPROVED", REJECTED = "REJECTED", INVALIDATED = "INVALIDATED", SUPERSEDED = "SUPERSEDED";

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "tender_id", nullable = false)
    private UUID tenderId;

    @Column(nullable = false, length = 30)
    private String stage;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "subject_version", length = 64)
    private String subjectVersion;

    @Column(name = "package_id")
    private UUID packageId;

    @Column(name = "package_sha256", length = 64)
    private String packageSha256;

    @Column(name = "pricing_approval_id")
    private UUID pricingApprovalId;

    @Column(name = "technical_approval_id")
    private UUID technicalApprovalId;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "decided_by", nullable = false)
    private UUID decidedBy;

    @Column(name = "decided_at", nullable = false)
    private Instant decidedAt;

    @Column(name = "invalidated_at")
    private Instant invalidatedAt;

    @Column(name = "invalidated_reason", columnDefinition = "TEXT")
    private String invalidatedReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Version
    private Long version;

    public static TenderApproval approved(TenantId tenantId, UUID tenderId, String stage, String subjectVersion, UUID packageId, String packageSha256,
                                          UUID pricingApprovalId, UUID technicalApprovalId, String note, UUID by) {
        TenderApproval a = base(tenantId, tenderId, stage, APPROVED, subjectVersion, note, by);
        a.packageId = packageId;
        a.packageSha256 = packageSha256;
        a.pricingApprovalId = pricingApprovalId;
        a.technicalApprovalId = technicalApprovalId;
        return a;
    }

    public static TenderApproval rejected(TenantId tenantId, UUID tenderId, String stage, String subjectVersion, String reason, UUID by) {
        return base(tenantId, tenderId, stage, REJECTED, subjectVersion, reason, by);
    }

    private static TenderApproval base(TenantId tenantId, UUID tenderId, String stage, String status, String subjectVersion, String note, UUID by) {
        TenderApproval a = new TenderApproval();
        a.tenantId = tenantId;
        a.tenderId = tenderId;
        a.stage = stage;
        a.status = status;
        a.subjectVersion = subjectVersion;
        a.note = note == null || note.isBlank() ? null : note.trim();
        a.decidedBy = by;
        a.decidedAt = Instant.now();
        return a;
    }

    /** The approved work changed (or the decision was reversed), so this approval no longer applies. Only an APPROVED row can be invalidated. */
    public void invalidate(String reason) {
        if (!APPROVED.equals(status)) throw new IllegalStateException("Only an approval that is in force can be invalidated.");
        this.status = INVALIDATED;
        this.invalidatedAt = Instant.now();
        this.invalidatedReason = reason;
        this.updatedAt = Instant.now();
    }

    /** A newer approval of the same step replaced this one. */
    public void supersede() {
        if (!APPROVED.equals(status)) return;
        this.status = SUPERSEDED;
        this.updatedAt = Instant.now();
    }

    public boolean isApproved() { return APPROVED.equals(status); }
}
