package za.co.handyflow.platform.compliancetender.domain.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.compliancetender.application.internal.SubmissionRecordRules;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/**
 * One attempt to hand a tender in: how, where, when, which package and its hash, and the proof it arrived. See V1024. The package is referenced by id
 * and hash, never copied; the receipt file lives in Evidence.
 */
@Entity
@Table(name = "tender_submissions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TenderSubmission {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "tender_id", nullable = false, updatable = false)
    private UUID tenderId;

    @Column(name = "package_id", updatable = false)
    private UUID packageId;

    @Column(name = "package_version_no", updatable = false)
    private Integer packageVersionNo;

    @Column(name = "package_hash", updatable = false)
    private String packageHash;

    @Column(nullable = false, updatable = false)
    private String method;

    @Column(nullable = false, updatable = false)
    private String destination;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private Instant submittedAt;

    @Column(name = "submitted_by", updatable = false)
    private UUID submittedBy;

    @Column(name = "submitted_by_name", updatable = false)
    private String submittedByName;

    @Column(name = "confirmation_number")
    private String confirmationNumber;

    @Column(nullable = false)
    private String status = SubmissionRecordRules.SUBMITTED;

    @Column(name = "receipt_evidence_id")
    private UUID receiptEvidenceId;

    @Column(name = "receipt_confirmed_at")
    private Instant receiptConfirmedAt;

    @Column(name = "receipt_confirmed_by")
    private UUID receiptConfirmedBy;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public static TenderSubmission record(TenantId tenantId, UUID tenderId, UUID packageId, Integer packageVersionNo, String packageHash, String method,
                                          String destination, Instant submittedAt, String confirmationNumber, UUID by, String byName) {
        TenderSubmission s = new TenderSubmission();
        s.tenantId = tenantId;
        s.tenderId = tenderId;
        s.packageId = packageId;
        s.packageVersionNo = packageVersionNo;
        s.packageHash = packageHash;
        s.method = method;
        s.destination = destination.trim();
        s.submittedAt = submittedAt;
        s.confirmationNumber = blankToNull(confirmationNumber);
        s.submittedBy = by;
        s.submittedByName = byName;
        s.createdAt = Instant.now();
        s.updatedAt = s.createdAt;
        return s;
    }

    /** The issuer's receipt is in: the file is the evidence, the number (if any) is what the receipt says. */
    public void confirmReceipt(UUID evidenceId, String confirmationNumber, UUID by) {
        if (!SubmissionRecordRules.awaitingProof(status)) throw new IllegalStateException("This submission is " + status + " and cannot be confirmed.");
        if (evidenceId == null) throw new IllegalArgumentException("A receipt file is required.");
        this.receiptEvidenceId = evidenceId;
        if (confirmationNumber != null && !confirmationNumber.isBlank()) this.confirmationNumber = confirmationNumber.trim();
        this.status = SubmissionRecordRules.RECEIPT_CONFIRMED;
        this.receiptConfirmedAt = Instant.now();
        this.receiptConfirmedBy = by;
    }

    public void markFailed(String reason) {
        if (!SubmissionRecordRules.awaitingProof(status)) throw new IllegalStateException("This submission is " + status + " and cannot be marked as failed.");
        if (!SubmissionRecordRules.hasFailureReason(reason)) throw new IllegalArgumentException("Say what went wrong.");
        this.status = SubmissionRecordRules.FAILED;
        this.failureReason = reason.trim();
    }

    /** A later attempt replaces this one while it is still waiting for proof. */
    public void supersede() {
        if (SubmissionRecordRules.awaitingProof(status)) this.status = SubmissionRecordRules.SUPERSEDED;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }
}
