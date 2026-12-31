package za.co.handyflow.platform.legalpractice.domain.model;

import za.co.handyflow.platform.shared.InvoiceVat;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The firm's own bill to a client. No separate line-item table — following
 * {@code RecAgencyInvoice}'s precedent (a placement invoice is
 * overwhelmingly one line, described directly on the entity rather than
 * forcing a multi-line structure the domain doesn't need) rather than
 * {@code accountant.FeeNote}'s own separate lines table. Full traceability
 * of what was actually billed still exists: every {@code LpTimeEntry}/
 * {@code LpDisbursement} rolled into this invoice is stamped with this
 * invoice's id via its own {@code markBilled(invoiceId)}, the exact
 * mechanism {@code AccTimeEntry.markBilled()} already uses. {@code matterId}
 * is nullable — a retainer-only invoice isn't tied to one matter.
 * <p>
 * VAT: flat rate applied uniformly across the whole invoice (no
 * multi-rate/zero-rated per-line handling — same simplification
 * {@code accountant} already made). The rate itself is caller-supplied
 * (see {@code create()}) rather than fixed on this entity — resolved via
 * {@code VatRateProvider} by {@code LpBillingService}, the module's one
 * real caller, so a future rate change here tracks every other module
 * automatically instead of needing this constant hunted down separately.
 */
@Entity
@Table(name = "lp_invoices")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LpInvoice {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "matter_id")
    private UUID matterId; // null for a retainer-only invoice

    @Column(name = "invoice_number", nullable = false)
    private String invoiceNumber;

    private String description;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "vat_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "amount_paid", nullable = false, precision = 15, scale = 2)
    private BigDecimal amountPaid = BigDecimal.ZERO;

    @Column(nullable = false, length = 20)
    private String status; // DRAFT | SENT | PARTIALLY_PAID | PAID | WRITTEN_OFF

    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    /** STANDARD, ZERO_RATED, EXEMPT, NOT_REGISTERED or MIXED; null on an invoice made before the company's VAT setting counted in every module. */
    @Column(name = "vat_type", length = 20) private String vatType;
    @Column(name = "vat_rate", precision = 5, scale = 2) private BigDecimal vatRate;
    /** Why a line is zero-rated or exempt. */
    @Column(name = "vat_reason", length = 300) private String vatReason;

    /** OLD, ISSUE or NONE: how the ledger got this invoice (see LpPostingSettings). Null for a draft. */
    @Column(name = "posting_rule", length = 10) private String postingRule;
    @Column(name = "written_off_on") private LocalDate writtenOffOn;

    /** Keeps how the VAT was worked out. Set once, when the invoice is made. */
    public void recordVat(InvoiceVat.Result vat) {
        this.vatType = vat.type();
        this.vatRate = vat.rate();
        this.vatReason = vat.reason();
    }

    /** VAT at the platform's rate, for the callers that know no company setting. */
    public static LpInvoice create(TenantId tenantId, UUID clientId, UUID matterId, String invoiceNumber,
                                    String description, LocalDate issueDate, LocalDate dueDate,
                                    BigDecimal subtotal, String notes, BigDecimal vatRateFraction) {
        BigDecimal vat = subtotal.multiply(vatRateFraction).setScale(2, RoundingMode.HALF_UP);
        return create(tenantId, clientId, matterId, invoiceNumber, description, issueDate, dueDate, subtotal, notes,
                new InvoiceVat.Result(subtotal, vat, subtotal.add(vat), java.util.List.of()));
    }

    public static LpInvoice create(TenantId tenantId, UUID clientId, UUID matterId, String invoiceNumber, String description, LocalDate issueDate, LocalDate dueDate,
                                    BigDecimal subtotal, String notes, InvoiceVat.Result vat) {
        LpInvoice inv = new LpInvoice();
        inv.tenantId = tenantId;
        inv.clientId = clientId;
        inv.matterId = matterId;
        inv.invoiceNumber = invoiceNumber;
        inv.description = description;
        inv.issueDate = issueDate != null ? issueDate : LocalDate.now();
        inv.dueDate = dueDate;
        inv.subtotal = subtotal;
        inv.vatAmount = vat.vat();
        inv.recordVat(vat);
        inv.totalAmount = inv.subtotal.add(inv.vatAmount);
        inv.amountPaid = BigDecimal.ZERO;
        inv.notes = notes;
        inv.status = "DRAFT";
        inv.createdAt = Instant.now();
        inv.updatedAt = Instant.now();
        return inv;
    }

    /** Sends the invoice under the rule that the firm's ledger follows now. */
    public void markSent(String postingRule) {
        markSent();
        this.postingRule = postingRule;
    }

    public void markSent() {
        if (!"DRAFT".equals(this.status)) {
            throw new IllegalStateException("Only a DRAFT invoice can be sent, current status: " + this.status);
        }
        this.status = "SENT";
        this.updatedAt = Instant.now();
    }

    public void applyPayment(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Payment amount must be positive");
        }
        if ("DRAFT".equals(this.status) || "WRITTEN_OFF".equals(this.status)) {
            throw new IllegalStateException("Cannot apply a payment to an invoice in status " + this.status);
        }
        this.amountPaid = this.amountPaid.add(amount);
        this.status = this.amountPaid.compareTo(this.totalAmount) >= 0 ? "PAID" : "PARTIALLY_PAID";
        this.updatedAt = Instant.now();
    }

    public void writeOff() {
        if ("PAID".equals(this.status)) {
            throw new IllegalStateException("A fully PAID invoice cannot be written off");
        }
        this.status = "WRITTEN_OFF";
        this.writtenOffOn = LocalDate.now();
        this.updatedAt = Instant.now();
    }

    public BigDecimal getOutstandingBalance() {
        return this.totalAmount.subtract(this.amountPaid);
    }

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }
}
