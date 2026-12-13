package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.projects.application.internal.ClaimRules;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A progress claim: the amount complete to date on each contract line, and what it asks the client to pay this time. */
@Entity
@Table(name = "project_claims")
@Getter
@NoArgsConstructor
public class ProjectClaim {

    @Id UUID id;
    @jakarta.persistence.Version @Column(nullable = false) long version;
    @Column(name = "tenant_id",  nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "claim_number", nullable = false) int claimNumber;
    @Column(name = "period_end", nullable = false) LocalDate periodEnd;
    @Column(nullable = false) String status = "DRAFT";
    @Column(name = "retention_pct", nullable = false) BigDecimal retentionPct = BigDecimal.ZERO;
    @Column(name = "gross_to_date", nullable = false)     BigDecimal grossToDate = BigDecimal.ZERO;
    @Column(name = "retention_to_date", nullable = false) BigDecimal retentionToDate = BigDecimal.ZERO;
    @Column(name = "net_to_date", nullable = false)       BigDecimal netToDate = BigDecimal.ZERO;
    @Column(name = "amount_due", nullable = false)        BigDecimal amountDue = BigDecimal.ZERO;
    String notes;
    @Column(name = "created_by")      UUID   createdBy;
    @Column(name = "created_by_name") String createdByName;
    @Column(name = "submitted_at")    Instant submittedAt;
    @Column(name = "cancelled_at")    Instant cancelledAt;
    @Column(name = "created_at", nullable = false) Instant createdAt;
    @Column(name = "updated_at", nullable = false) Instant updatedAt;

    public static ProjectClaim create(UUID tenantId, UUID projectId, int claimNumber, LocalDate periodEnd, BigDecimal retentionPct,
                                      UUID by, String byName) {
        ProjectClaim c = new ProjectClaim();
        c.id = UUID.randomUUID();
        c.tenantId = tenantId; c.projectId = projectId; c.claimNumber = claimNumber; c.periodEnd = periodEnd;
        c.retentionPct = retentionPct == null ? BigDecimal.ZERO : retentionPct;
        c.createdBy = by; c.createdByName = byName;
        c.createdAt = Instant.now(); c.updatedAt = c.createdAt;
        return c;
    }

    public boolean isDraft() { return "DRAFT".equals(status); }

    public void edit(LocalDate periodEnd, BigDecimal retentionPct, String notes) {
        requireDraft();
        if (periodEnd != null) this.periodEnd = periodEnd;
        if (retentionPct != null) this.retentionPct = retentionPct;
        this.notes = notes;
        this.updatedAt = Instant.now();
    }

    public void saveTotals(ClaimRules.Totals t) {
        this.grossToDate = t.gross(); this.retentionToDate = t.retention(); this.netToDate = t.net(); this.amountDue = t.due();
        this.updatedAt = Instant.now();
    }

    public void submit() {
        requireDraft();
        this.status = "SUBMITTED"; this.submittedAt = Instant.now(); this.updatedAt = this.submittedAt;
    }

    public void cancel() {
        if ("CANCELLED".equals(status)) throw new IllegalStateException("The claim is already cancelled");
        this.status = "CANCELLED"; this.cancelledAt = Instant.now(); this.updatedAt = this.cancelledAt;
    }

    private void requireDraft() {
        if (!isDraft()) throw new IllegalStateException("Only a draft claim can be changed");
    }
}
