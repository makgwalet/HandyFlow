package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A subcontractor's claim on an order: what they say is complete in total, and what we certify. */
@Entity
@Table(name = "project_subcontract_claims")
@Getter
@NoArgsConstructor
public class SubcontractClaim {

    @Id UUID id;
    @jakarta.persistence.Version @Column(nullable = false) long version;
    @Column(name = "tenant_id",  nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "order_id",   nullable = false) UUID orderId;
    @Column(name = "claim_number", nullable = false) int claimNumber;
    @Column(name = "period_end", nullable = false) LocalDate periodEnd;
    @Column(nullable = false) String status = "DRAFT";
    @Column(name = "claimed_gross", nullable = false) BigDecimal claimedGross = BigDecimal.ZERO;
    @Column(nullable = false) BigDecimal gross = BigDecimal.ZERO;
    @Column(nullable = false) BigDecimal retention = BigDecimal.ZERO;
    @Column(nullable = false) BigDecimal net = BigDecimal.ZERO;
    @Column(nullable = false) BigDecimal due = BigDecimal.ZERO;
    @Column(name = "previous_net", nullable = false) BigDecimal previousNet = BigDecimal.ZERO;
    @Column(nullable = false) BigDecimal contra = BigDecimal.ZERO;
    @Column(name = "vat_amount") BigDecimal vatAmount;
    @Column(name = "bill_id") UUID billId;
    @Column(name = "bill_number") String billNumber;
    String notes;
    @Column(name = "compliance_override_reason") String complianceOverrideReason;
    @Column(name = "certified_by") UUID certifiedBy;
    @Column(name = "certified_by_name") String certifiedByName;
    @Column(name = "certified_at") Instant certifiedAt;
    @Column(name = "created_by") UUID createdBy;
    @Column(name = "created_by_name") String createdByName;
    @Column(name = "created_at", nullable = false) Instant createdAt;
    @Column(name = "updated_at", nullable = false) Instant updatedAt;

    public static SubcontractClaim create(UUID tenantId, UUID projectId, UUID orderId, int number, LocalDate periodEnd, UUID by, String byName) {
        SubcontractClaim c = new SubcontractClaim();
        c.id = UUID.randomUUID(); c.tenantId = tenantId; c.projectId = projectId; c.orderId = orderId; c.claimNumber = number;
        c.periodEnd = periodEnd; c.createdBy = by; c.createdByName = byName; c.createdAt = Instant.now(); c.updatedAt = c.createdAt;
        return c;
    }

    public void setFigures(LocalDate periodEnd, String notes, BigDecimal claimedGross, BigDecimal gross, BigDecimal retention,
                           BigDecimal net, BigDecimal due, BigDecimal previousNet) {
        requireStatus("DRAFT");
        this.periodEnd = periodEnd; this.notes = notes; this.claimedGross = claimedGross; this.gross = gross; this.retention = retention;
        this.net = net; this.due = due; this.previousNet = previousNet; this.updatedAt = Instant.now();
    }

    public void setContra(BigDecimal contra) { requireStatus("DRAFT"); this.contra = contra; this.updatedAt = Instant.now(); }

    public void certify(String overrideReason, UUID by, String byName) {
        requireStatus("DRAFT");
        this.status = "CERTIFIED"; this.certifiedBy = by; this.certifiedByName = byName; this.certifiedAt = Instant.now();
        this.complianceOverrideReason = overrideReason == null || overrideReason.isBlank() ? null : overrideReason.trim();
        this.updatedAt = this.certifiedAt;
    }

    public void markBilled(UUID billId, String billNumber, BigDecimal vat) {
        requireStatus("CERTIFIED");
        this.status = "BILLED"; this.billId = billId; this.billNumber = billNumber; this.vatAmount = vat; this.updatedAt = Instant.now();
    }

    public void cancel() {
        if (!"DRAFT".equals(status) && !"CERTIFIED".equals(status)) throw new IllegalStateException("This claim cannot be cancelled");
        this.status = "CANCELLED"; this.updatedAt = Instant.now();
    }

    private void requireStatus(String s) { if (!s.equals(status)) throw new IllegalStateException("The claim is " + status.toLowerCase()); }
}
