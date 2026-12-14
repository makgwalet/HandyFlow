package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A package awarded to one supplier at an agreed amount (ex VAT), with the retention we hold back. */
@Entity
@Table(name = "project_subcontract_orders")
@Getter
@NoArgsConstructor
public class SubcontractOrder {

    @Id UUID id;
    @jakarta.persistence.Version @Column(nullable = false) long version;
    @Column(name = "tenant_id",  nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "package_id", nullable = false) UUID packageId;
    @Column(name = "order_number", nullable = false) int orderNumber;
    @Column(name = "supplier_id",   nullable = false) UUID supplierId;
    @Column(name = "supplier_name", nullable = false) String supplierName;
    @Column(name = "budget_line_id") UUID budgetLineId;
    @Column(nullable = false) BigDecimal amount = BigDecimal.ZERO;
    @Column(name = "retention_pct", nullable = false) BigDecimal retentionPct = BigDecimal.ZERO;
    @Column(name = "start_date") LocalDate startDate;
    @Column(name = "end_date")   LocalDate endDate;
    @Column(nullable = false) String status = "DRAFT";
    @Column(nullable = false) BigDecimal committed = BigDecimal.ZERO;
    @Column(name = "commit_seq", nullable = false) int commitSeq;
    @Column(name = "compliance_override_reason") String complianceOverrideReason;
    @Column(name = "override_by")      UUID   overrideBy;
    @Column(name = "override_by_name") String overrideByName;
    @Column(name = "issued_at")    Instant issuedAt;
    @Column(name = "cancelled_at") Instant cancelledAt;
    @Column(name = "created_by")      UUID   createdBy;
    @Column(name = "created_by_name") String createdByName;
    @Column(name = "created_at", nullable = false) Instant createdAt;
    @Column(name = "updated_at", nullable = false) Instant updatedAt;

    public static SubcontractOrder create(UUID tenantId, UUID projectId, UUID packageId, int number, UUID supplierId, String supplierName,
                                          UUID budgetLineId, BigDecimal retentionPct, LocalDate start, LocalDate end, UUID by, String byName) {
        SubcontractOrder o = new SubcontractOrder();
        o.id = UUID.randomUUID();
        o.tenantId = tenantId; o.projectId = projectId; o.packageId = packageId; o.orderNumber = number;
        o.supplierId = supplierId; o.supplierName = supplierName; o.budgetLineId = budgetLineId;
        o.retentionPct = retentionPct == null ? BigDecimal.ZERO : retentionPct; o.startDate = start; o.endDate = end;
        o.createdBy = by; o.createdByName = byName;
        o.createdAt = Instant.now(); o.updatedAt = o.createdAt;
        return o;
    }

    public void edit(UUID supplierId, String supplierName, UUID budgetLineId, BigDecimal retentionPct, LocalDate start, LocalDate end, BigDecimal amount) {
        requireStatus("DRAFT", "Only a draft order can be changed");
        this.supplierId = supplierId; this.supplierName = supplierName; this.budgetLineId = budgetLineId;
        this.retentionPct = retentionPct == null ? BigDecimal.ZERO : retentionPct;
        this.startDate = start; this.endDate = end; this.amount = amount; this.updatedAt = Instant.now();
    }

    public void setAmount(BigDecimal amount) { this.amount = amount; this.updatedAt = Instant.now(); }

    public void issue(String overrideReason, UUID by, String byName) {
        requireStatus("DRAFT", "Only a draft order can be issued");
        this.status = "ISSUED"; this.issuedAt = Instant.now(); this.updatedAt = this.issuedAt;
        if (overrideReason != null && !overrideReason.isBlank()) {
            this.complianceOverrideReason = overrideReason.trim(); this.overrideBy = by; this.overrideByName = byName;
        }
    }

    public void complete() {
        requireStatus("ISSUED", "Only an issued order can be marked complete");
        this.status = "COMPLETE"; this.updatedAt = Instant.now();
    }

    public void cancel() {
        if ("CANCELLED".equals(status) || "COMPLETE".equals(status)) throw new IllegalStateException("This order cannot be cancelled");
        this.status = "CANCELLED"; this.cancelledAt = Instant.now(); this.updatedAt = this.cancelledAt;
    }

    /** Records that the commitment on the project is now {@code value}; returns the key number of this adjustment. */
    public int recordCommitment(BigDecimal value) {
        this.committed = value; this.commitSeq = this.commitSeq + 1; this.updatedAt = Instant.now();
        return this.commitSeq;
    }

    private void requireStatus(String s, String message) { if (!s.equals(status)) throw new IllegalStateException(message); }
}
