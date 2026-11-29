package za.co.handyflow.platform.accounting.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "acc_vat_periods")
@Getter
@NoArgsConstructor
public class AccVatPeriod {

    @Id UUID id;
    @Column(name = "tenant_id")    UUID tenantId;
    @Column(name = "period_start") LocalDate periodStart;
    @Column(name = "period_end")   LocalDate periodEnd;
    String status;
    @Column(name = "output_vat")   BigDecimal outputVat  = BigDecimal.ZERO;
    @Column(name = "input_vat")    BigDecimal inputVat   = BigDecimal.ZERO;
    @Column(name = "submitted_at") Instant submittedAt;
    // Set when a VAT201 is attached; cleared when the entries change or the period is reopened (it must be attached again).
    @Column(name = "vat201_attached_at") Instant vat201AttachedAt;
    // Set when the period is closed under the rules that require an attached VAT201 (a period is locked only then).
    @Column(name = "closed_at")    Instant closedAt;
    @Column(name = "closed_by")    UUID closedBy;
    @Column(name = "reopened_at")  Instant reopenedAt;
    @Column(name = "reopened_by")  UUID reopenedBy;
    @Column(name = "reopen_reason") String reopenReason;
    @Column(name = "created_at")   Instant createdAt;
    @Column(name = "updated_at")   Instant updatedAt;

    public static AccVatPeriod create(TenantId tenantId,
                                      LocalDate periodStart, LocalDate periodEnd) {
        AccVatPeriod v = new AccVatPeriod();
        v.id          = UUID.randomUUID();
        v.tenantId    = tenantId.getValue();
        v.periodStart = periodStart;
        v.periodEnd   = periodEnd;
        v.status      = "OPEN";
        v.outputVat   = BigDecimal.ZERO;
        v.inputVat    = BigDecimal.ZERO;
        v.createdAt   = Instant.now();
        v.updatedAt   = Instant.now();
        return v;
    }

    public void addOutputVat(BigDecimal amount) {
        this.outputVat = this.outputVat.add(amount);
        this.updatedAt = Instant.now();
    }

    public void addInputVat(BigDecimal amount) {
        this.inputVat  = this.inputVat.add(amount);
        this.updatedAt = Instant.now();
    }

    // WHY THIS EXISTS, SEPARATE FROM addOutputVat/addInputVat ABOVE:
    // those are additive and nothing in the codebase actually calls them
    // — outputVat/inputVat sit permanently at zero on every period ever
    // created. This is a REPLACE, not an add: attaching a freshly
    // calculated VAT201 result to a period should set it to that result,
    // not accumulate on top of whatever was there before. Re-attaching
    // after a late invoice gets added (a real, expected workflow) stays
    // idempotent this way — the period always reflects the most recent
    // calculation, not a running total of every time someone clicked
    // "attach".
    public void attachVat201Result(BigDecimal outputVat, BigDecimal inputVat) {
        this.outputVat = outputVat;
        this.inputVat  = inputVat;
        this.updatedAt = Instant.now();
    }

    public BigDecimal getVatPayable() {
        return outputVat.subtract(inputVat);
    }

    public void close()  { this.status = "CLOSED"; this.updatedAt = Instant.now(); }

    /** Closes the period and records who did it: from now the ledger takes nothing dated inside it. */
    public void close(UUID by) {
        this.status    = "CLOSED";
        this.closedAt  = Instant.now();
        this.closedBy  = by;
        this.updatedAt = Instant.now();
    }

    /** Opens a closed period again, with the reason. The VAT201 must be attached afresh before it can be closed. */
    public void reopen(UUID by, String reason) {
        this.status           = "OPEN";
        this.closedAt         = null;
        this.closedBy         = null;
        this.vat201AttachedAt = null;
        this.reopenedAt       = Instant.now();
        this.reopenedBy       = by;
        this.reopenReason     = reason;
        this.updatedAt        = Instant.now();
    }

    public void markAttached()     { this.vat201AttachedAt = Instant.now(); this.updatedAt = Instant.now(); }
    public void clearAttachment()  { this.vat201AttachedAt = null; this.updatedAt = Instant.now(); }
    public void submit() {
        this.status      = "SUBMITTED";
        this.submittedAt = Instant.now();
        this.updatedAt   = Instant.now();
    }
}