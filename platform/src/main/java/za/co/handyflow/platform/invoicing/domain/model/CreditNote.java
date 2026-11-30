package za.co.handyflow.platform.invoicing.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

/**
 * FIX: "no credit note PDF" gap — TenantSequenceService's own doc comment
 * already anticipated a "CREDIT_NOTE" sequence ("in future 'CREDIT_NOTE'
 * or 'RECEIPT'"); this is that missing piece.
 * <p>
 * Deliberately does NOT mutate Invoice.total/amountPaid/status. Those
 * represent what was originally invoiced and paid; a credit note is a
 * separate accounting document that nets against them in reporting, not a
 * rewrite of the original invoice — the same reasoning ReceiptPdfService's
 * own doc comment gives for why a receipt is its own artifact rather than
 * a restated invoice. Computing "net amount actually owed" (invoice.total
 * − invoice.amountPaid − sum of credit notes against it) is left to
 * callers/reporting, not baked into Invoice itself, to avoid touching
 * Invoice's existing payment/status logic that other flows already depend
 * on.
 */
@Entity
@Table(name = "credit_notes")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreditNote {

    @Id
    private UUID id;

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(name = "credit_note_number", nullable = false)
    private String creditNoteNumber;

    private String reason;
    private String description;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "vat_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal vatTotal;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal total;

    @Column(nullable = false)
    private String currency = "ZAR";

    /** Finance patch F9: when it took effect; null while waiting for approval or after rejection. */
    @Column(name = "issued_at")
    private Instant issuedAt;

    /** Finance patch F9: PENDING_APPROVAL, ISSUED or REJECTED. */
    @Column(nullable = false)
    private String status = "ISSUED";

    @Column(name = "created_by")       private UUID createdBy;
    @Column(name = "decided_by")       private UUID decidedBy;
    @Column(name = "decided_at")       private Instant decidedAt;
    @Column(name = "rejection_reason") private String rejectionReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Subtotal and VAT of a credit for this amount (ex VAT) at this rate; the same sums {@link #create} uses. */
    public static BigDecimal[] amounts(BigDecimal amountExVat, BigDecimal vatRate) {
        BigDecimal subtotal = amountExVat.setScale(2, RoundingMode.HALF_UP);
        BigDecimal rate = vatRate != null ? vatRate : new BigDecimal("15.00");
        BigDecimal vat = subtotal.multiply(rate).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        return new BigDecimal[]{subtotal, vat};
    }

    public static CreditNote create(TenantId tenantId, UUID invoiceId, String creditNoteNumber,
                                    String reason, String description,
                                    BigDecimal amountExVat, BigDecimal vatRate, String currency) {
        BigDecimal[] a = amounts(amountExVat, vatRate);
        return build(tenantId, invoiceId, creditNoteNumber, reason, description, a[0], a[1], currency);
    }

    /** A credit note whose VAT is already worked out (credit for chosen invoice lines, which may carry different rates). */
    public static CreditNote createWithVat(TenantId tenantId, UUID invoiceId, String creditNoteNumber,
                                           String reason, String description,
                                           BigDecimal subtotal, BigDecimal vatTotal, String currency) {
        return build(tenantId, invoiceId, creditNoteNumber, reason, description, subtotal, vatTotal, currency);
    }

    private static CreditNote build(TenantId tenantId, UUID invoiceId, String creditNoteNumber, String reason, String description,
                                    BigDecimal subtotal, BigDecimal vatTotal, String currency) {
        CreditNote cn = new CreditNote();
        cn.id = UUID.randomUUID();
        cn.tenantId = tenantId;
        cn.invoiceId = invoiceId;
        cn.creditNoteNumber = creditNoteNumber;
        cn.reason = reason;
        cn.description = description;
        cn.subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);
        cn.vatTotal = vatTotal.setScale(2, RoundingMode.HALF_UP);
        cn.total = cn.subtotal.add(cn.vatTotal);
        cn.currency = currency != null ? currency : "ZAR";
        cn.issuedAt = null;
        cn.status = "PENDING_APPROVAL";
        cn.createdAt = Instant.now();
        return cn;
    }

    /** Finance patch F9: who raised it. */
    public void raisedBy(UUID by) { this.createdBy = by; }

    /** Finance patch F9: takes effect (applied to the invoice, emailed and posted by the caller). */
    public void issue(UUID decidedBy) {
        if (!"PENDING_APPROVAL".equals(status)) throw new IllegalStateException("Only a credit note waiting for approval can be issued");
        this.status = "ISSUED";
        this.issuedAt = Instant.now();
        this.decidedBy = decidedBy;
        this.decidedAt = this.issuedAt;
    }

    public void reject(UUID decidedBy, String reason) {
        if (!"PENDING_APPROVAL".equals(status)) throw new IllegalStateException("Only a credit note waiting for approval can be rejected");
        this.status = "REJECTED";
        this.decidedBy = decidedBy;
        this.decidedAt = Instant.now();
        this.rejectionReason = reason;
    }

    public boolean isIssued() { return "ISSUED".equals(status); }
}
