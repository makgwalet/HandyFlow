package za.co.handyflow.platform.recruitmentagency.domain.model;

import za.co.handyflow.platform.shared.InvoiceVat;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * An invoice the agency sends to a client for one confirmed placement.
 * Same status-lifecycle shape as PayFeeNote (DRAFT -> SENT ->
 * PARTIAL/PAID) — that pattern is proven and worth reusing. Unlike
 * PayFeeNote, this doesn't need a separate line-item table: a
 * recruitment placement invoice is overwhelmingly one line (the
 * placement fee itself), described directly on this entity rather than
 * forcing a multi-line structure the domain doesn't actually need.
 * <p>
 * If a genuine second line ever becomes necessary (e.g. a partial
 * guarantee-period refund credited against a later invoice), that's
 * real, separate follow-up work — not pre-built here speculatively.
 */
@Entity
@Table(name = "reca_invoices")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyInvoice {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    /** The placement this fee invoice is for: one invoice per placement (unique constraint). Empty for a temp staffing invoice. */
    @Column(name = "placement_id", unique = true)
    private UUID placementId;

    /** PLACEMENT (a fee for one placement) or TEMP (approved temp hours). */
    @Column(name = "kind", nullable = false)
    private String kind = "PLACEMENT";

    @Column(name = "invoice_number", nullable = false)
    private String invoiceNumber;

    @Column(name = "description", nullable = false)
    private String description; // e.g. "Placement fee — [Candidate] for [Requisition]"

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "subtotal", nullable = false, precision = 15, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "vat_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal vatAmount;

    @Column(name = "total", nullable = false, precision = 15, scale = 2)
    private BigDecimal total;

    @Column(name = "amount_paid", nullable = false, precision = 15, scale = 2)
    private BigDecimal amountPaid = BigDecimal.ZERO;

    /** Total of credit notes issued against this invoice. */
    @Column(name = "credited_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditedAmount = BigDecimal.ZERO;

    /** Total refunded to the client after a paid invoice was credited. */
    @Column(name = "refunded_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    @Column(name = "status", nullable = false)
    private String status = "DRAFT"; // DRAFT | SENT | PARTIAL | PAID | OVERDUE

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "credit_note_required", nullable = false)
    private boolean creditNoteRequired = false;

    @Column(name = "credit_note_reason", columnDefinition = "TEXT")
    private String creditNoteReason;

    /** Optimistic lock: two people saving the same record at once no longer overwrite each other (hardening patch). */
    @Version
    private Long version;

    /** STANDARD, ZERO_RATED, EXEMPT, NOT_REGISTERED or MIXED; null on an invoice made before the company's VAT setting counted in every module. */
    @Column(name = "vat_type", length = 20) private String vatType;
    @Column(name = "vat_rate", precision = 5, scale = 2) private BigDecimal vatRate;
    /** Why a line is zero-rated or exempt. */
    @Column(name = "vat_reason", length = 300) private String vatReason;

    /** Keeps how the VAT was worked out. Set once, when the invoice is made. */
    public void recordVat(InvoiceVat.Result vat) {
        this.vatType = vat.type();
        this.vatRate = vat.rate();
        this.vatReason = vat.reason();
    }

    public static RecAgencyInvoice create(UUID tenantId, UUID clientId, UUID placementId,
                                          String invoiceNumber, String description,
                                          LocalDate invoiceDate, LocalDate dueDate,
                                          BigDecimal subtotal, BigDecimal vatAmount) {
        RecAgencyInvoice inv = new RecAgencyInvoice();
        inv.tenantId = tenantId;
        inv.clientId = clientId;
        inv.placementId = placementId;
        inv.invoiceNumber = invoiceNumber;
        inv.description = description;
        inv.invoiceDate = invoiceDate;
        inv.dueDate = dueDate;
        inv.subtotal = subtotal;
        inv.vatAmount = vatAmount;
        inv.total = subtotal.add(vatAmount);
        inv.status = "DRAFT";
        inv.createdAt = Instant.now();
        return inv;
    }

    /** An invoice for approved temp hours. It is not tied to a placement. */
    public static RecAgencyInvoice createTemp(UUID tenantId, UUID clientId, String invoiceNumber, String description,
                                              LocalDate invoiceDate, LocalDate dueDate, BigDecimal subtotal, BigDecimal vatAmount) {
        RecAgencyInvoice inv = create(tenantId, clientId, null, invoiceNumber, description, invoiceDate, dueDate, subtotal, vatAmount);
        inv.kind = "TEMP";
        return inv;
    }

    public boolean isTemp() {
        return "TEMP".equals(kind);
    }

    public void markSent() {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only DRAFT invoices can be sent");
        this.status = "SENT";
        this.sentAt = Instant.now();
    }

    public void recordPayment(BigDecimal amount) {
        this.amountPaid = this.amountPaid.add(amount);
        if (this.amountPaid.add(this.creditedAmount).compareTo(this.total) >= 0) {
            this.status = "PAID";
            this.paidAt = Instant.now();
        } else if (this.amountPaid.compareTo(BigDecimal.ZERO) > 0) {
            this.status = "PARTIAL";
        }
    }

    public BigDecimal balance() {
        return total.subtract(amountPaid).subtract(creditedAmount).max(BigDecimal.ZERO);
    }

    /** Money still to be paid back to the client: what they paid beyond what they now owe after credit notes, less refunds already made. */
    public BigDecimal refundDue() {
        return amountPaid.add(creditedAmount).subtract(total).subtract(refundedAmount).max(BigDecimal.ZERO);
    }

    /** Records money paid back to the client. */
    public void applyRefund(BigDecimal amount) {
        this.refundedAmount = this.refundedAmount.add(amount);
    }

    /** Applies a credit note. A credit settles the guarantee question, so the "credit note needed" flag is cleared. */
    public void applyCredit(BigDecimal amount) {
        this.creditedAmount = this.creditedAmount.add(amount);
        this.creditNoteRequired = false;
        this.creditNoteReason = null;
        if (this.creditedAmount.compareTo(this.total) >= 0) {
            this.status = "CREDITED";
        } else if (!"PAID".equals(this.status) && !"DRAFT".equals(this.status)
                && this.amountPaid.add(this.creditedAmount).compareTo(this.total) >= 0) {
            this.status = "PAID";
            this.paidAt = Instant.now();
        }
    }

    public void flagForCreditNote(String reason) {
        this.creditNoteRequired = true;
        this.creditNoteReason = reason;
    }
}