package za.co.handyflow.platform.complianceservices.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/**
 * The client's decision on a client tender, given in the portal by their authorised representative. {@code subjectVersion} is a fingerprint of exactly what was
 * approved. The row is never edited except to say it no longer applies; the table is the history. The decider's name and email are kept on the row so the record
 * reads the same even if the portal account later changes.
 */
@Entity
@Table(name = "client_tender_approvals")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ClientTenderApproval {

    public static final String APPROVED = "APPROVED", REJECTED = "REJECTED", INVALIDATED = "INVALIDATED";

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "client_tender_id", nullable = false)
    private UUID clientTenderId;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "subject_version", length = 64)
    private String subjectVersion;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "decided_by_portal_user", nullable = false)
    private UUID decidedByPortalUser;

    @Column(name = "decided_by_name", nullable = false, length = 200)
    private String decidedByName;

    @Column(name = "decided_by_email", nullable = false)
    private String decidedByEmail;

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

    public static ClientTenderApproval decide(TenantId tenantId, UUID clientTenderId, boolean approve, String subjectVersion, String note,
                                              UUID portalUserId, String name, String email) {
        ClientTenderApproval a = new ClientTenderApproval();
        a.tenantId = tenantId;
        a.clientTenderId = clientTenderId;
        a.status = approve ? APPROVED : REJECTED;
        a.subjectVersion = approve ? subjectVersion : null;
        a.note = note == null || note.isBlank() ? null : note.trim();
        a.decidedByPortalUser = portalUserId;
        a.decidedByName = name;
        a.decidedByEmail = email;
        a.decidedAt = Instant.now();
        return a;
    }

    public boolean isApproved() { return APPROVED.equals(status); }

    public void invalidate(String reason) {
        if (!isApproved()) throw new IllegalStateException("Only an approval that is in force can be ended.");
        this.status = INVALIDATED;
        this.invalidatedAt = Instant.now();
        this.invalidatedReason = reason;
        this.updatedAt = Instant.now();
    }
}
