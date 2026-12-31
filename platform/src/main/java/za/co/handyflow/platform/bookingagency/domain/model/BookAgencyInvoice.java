package za.co.handyflow.platform.bookingagency.domain.model;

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
 * A flat monthly retainer invoice — genuinely different shape from
 * RecAgencyInvoice (tied to one specific placement) since a retainer
 * charge isn't tied to any single booking. Tracks a BILLING PERIOD
 * instead, with a uniqueness constraint (see migration) preventing the
 * same client being billed twice for the same month — the structural
 * equivalent of "one invoice per placement" for a periodic charge
 * rather than a per-event one.
 */
@Entity
@Table(name = "booka_invoices")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookAgencyInvoice {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "invoice_number", nullable = false)
    private String invoiceNumber;

    @Column(name = "description", nullable = false)
    private String description;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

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

    @Column(name = "status", nullable = false)
    private String status = "DRAFT"; // DRAFT | SENT | PARTIAL | PAID | OVERDUE | VOID (see InvoiceRules)

    @Column(name = "void_reason")
    private String voidReason;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "credited_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditedAmount = BigDecimal.ZERO;

    /** Credit moved onto (+) or off (-) this invoice from the same client's other invoices. Posts nothing to the ledger. */
    @Column(name = "credit_moved", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditMoved = BigDecimal.ZERO;

    @Column(name = "last_reminder_at")
    private Instant lastReminderAt;

    @Column(name = "reminder_count", nullable = false)
    private int reminderCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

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

    public static BookAgencyInvoice create(UUID tenantId, UUID clientId, String invoiceNumber,
                                           String description, LocalDate periodStart, LocalDate periodEnd,
                                           LocalDate invoiceDate, LocalDate dueDate, BigDecimal subtotal, BigDecimal vatAmount) {
        BookAgencyInvoice inv = new BookAgencyInvoice();
        inv.tenantId = tenantId;
        inv.clientId = clientId;
        inv.invoiceNumber = invoiceNumber;
        inv.description = description;
        inv.periodStart = periodStart;
        inv.periodEnd = periodEnd;
        inv.invoiceDate = invoiceDate;
        inv.dueDate = dueDate;
        inv.subtotal = subtotal;
        inv.vatAmount = vatAmount;
        inv.total = subtotal.add(vatAmount);
        inv.status = "DRAFT";
        inv.createdAt = Instant.now();
        return inv;
    }

    public void markSent() {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only DRAFT invoices can be sent");
        this.status = "SENT";
        this.sentAt = Instant.now();
    }

    /** Adds a payment. The caller has already checked it with InvoiceRules.paymentProblem. */
    public void recordPayment(BigDecimal amount, LocalDate today) {
        this.amountPaid = this.amountPaid.add(amount);
        this.status = InvoiceRules.statusAfterPayment(total.subtract(netCredit()), amountPaid, dueDate, today);
        if (InvoiceRules.PAID.equals(status)) this.paidAt = Instant.now();
    }

    /** Takes the invoice out of what is owed. The caller has already checked it with InvoiceRules.voidProblem. */
    public void voidInvoice(String reason) {
        this.status = InvoiceRules.VOID;
        this.voidReason = reason;
        this.voidedAt = Instant.now();
    }

    /** Adds a credit note's amount. The caller has already checked it with CreditRules.problem. */
    public void applyCredit(BigDecimal amount, LocalDate today) {
        this.creditedAmount = this.creditedAmount.add(amount);
        this.status = CreditRules.statusAfterCredit(status, total, amountPaid, netCredit(), dueDate, today);
        if (InvoiceRules.PAID.equals(status) && paidAt == null) this.paidAt = Instant.now();
    }

    /** Credit that counts against the invoice: credit notes plus credit moved on (less credit moved off). */
    public BigDecimal netCredit() {
        return creditedAmount.add(creditMoved);
    }

    /** What is still owed: the total less money received and less credit. Below zero means this invoice holds credit on the client's account. */
    public BigDecimal balance() {
        return total.subtract(amountPaid).subtract(netCredit());
    }

    /** Credit moved onto this invoice (positive) or off it (negative). The caller has checked it with CreditMoveRules. */
    public void moveCredit(BigDecimal delta, LocalDate today) {
        this.creditMoved = this.creditMoved.add(delta);
        this.status = CreditMoveRules.statusAfterMove(status, balance(), amountPaid, creditMoved, dueDate, today);
        if (InvoiceRules.PAID.equals(status) && paidAt == null) this.paidAt = Instant.now();
    }
}