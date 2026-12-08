package za.co.handyflow.platform.accountant.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity(name = "AccountantFeeNote")
@Table(name = "acc_fee_notes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FeeNote {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id",      nullable = false) private UUID       tenantId;
    @Column(name = "client_id",      nullable = false) private UUID       clientId;
    @Column(name = "invoice_number", nullable = false) private String     invoiceNumber;
    @Column(name = "invoice_date",   nullable = false) private LocalDate  invoiceDate;
    @Column(name = "due_date",       nullable = false) private LocalDate  dueDate;

    @Column(name = "subtotal",  nullable = false, precision = 15, scale = 2) private BigDecimal subtotal;
    @Column(name = "vat_amount",nullable = false, precision = 15, scale = 2) private BigDecimal vatAmount = BigDecimal.ZERO;
    @Column(name = "total",     nullable = false, precision = 15, scale = 2) private BigDecimal total;

    @Column(name = "status",       nullable = false) private String  status = "DRAFT";
    @Column(name = "recurring",    nullable = false) private boolean recurring;
    @Column(name = "recurrence_day")                 private Integer recurrenceDay;
    @Column(name = "fixed_fee", precision = 15, scale = 2) private BigDecimal fixedFee;
    @Column(name = "notes", columnDefinition = "TEXT") private String notes;
    @Column(name = "amount_paid",     nullable = false, precision = 15, scale = 2) private BigDecimal amountPaid = BigDecimal.ZERO;
    @Column(name = "credited_amount", nullable = false, precision = 15, scale = 2) private BigDecimal creditedAmount = BigDecimal.ZERO;
    @Column(name = "cancelled_at")    private Instant cancelledAt;
    @Column(name = "written_off_at")  private Instant writtenOffAt;
    @Column(name = "write_off_reason") private String writeOffReason;
    @Column(name = "write_off_amount", precision = 15, scale = 2) private BigDecimal writeOffAmount;
    @Column(name = "sent_at")  private Instant sentAt;
    @Column(name = "paid_at")  private Instant paidAt;

    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false)                     private Instant updatedAt;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "fee_note_id")
    @OrderBy("line_order ASC")
    private List<FeeNoteLine> lines = new ArrayList<>();

    // ── Factory ───────────────────────────────────────────────────────────────

    public static FeeNote create(UUID tenantId, UUID clientId, String invoiceNumber,
                                 LocalDate invoiceDate, LocalDate dueDate,
                                 BigDecimal subtotal, BigDecimal vatAmount) {
        FeeNote f = new FeeNote();
        f.tenantId      = tenantId;
        f.clientId      = clientId;
        f.invoiceNumber = invoiceNumber;
        f.invoiceDate   = invoiceDate;
        f.dueDate       = dueDate;
        f.subtotal      = subtotal;
        f.vatAmount     = vatAmount != null ? vatAmount : BigDecimal.ZERO;
        f.total         = subtotal.add(f.vatAmount);
        f.createdAt     = Instant.now();
        f.updatedAt     = Instant.now();
        return f;
    }

    // ── State machine ─────────────────────────────────────────────────────────

    /** A draft takes its tax invoice number when it is issued. */
    public void reNumber(String newNumber) {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only a draft can be renumbered");
        this.invoiceNumber = newNumber;
        this.updatedAt = Instant.now();
    }

    /** A draft can be re-dated before it is issued; the due date keeps the same number of days after it. */
    public void redate(LocalDate newInvoiceDate) {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only a draft can be re-dated");
        long terms = java.time.temporal.ChronoUnit.DAYS.between(invoiceDate, dueDate);
        this.invoiceDate = newInvoiceDate;
        this.dueDate = newInvoiceDate.plusDays(Math.max(terms, 0));
        this.updatedAt = Instant.now();
    }

    /** What is still owed. */
    public BigDecimal balance() {
        BigDecimal b = total.subtract(amountPaid).subtract(creditedAmount);
        return b.signum() < 0 ? BigDecimal.ZERO : b;
    }

    /** Issue the fee note. Only a draft changes state; calling it again on an issued note changes nothing. */
    public void markSent() {
        if (!"DRAFT".equals(status)) return;
        this.status    = "SENT";
        this.sentAt    = Instant.now();
        this.updatedAt = Instant.now();
    }

    public void markPaid() {
        this.status    = "PAID";
        this.paidAt    = Instant.now();
        this.updatedAt = Instant.now();
    }

    /** Record that the payments to date add up to {@code totalPaidToDate}. */
    public void applyPayment(BigDecimal totalPaidToDate) {
        if (!java.util.Set.of("SENT", "PARTIAL", "OVERDUE").contains(status)) {
            throw new IllegalStateException("Cannot record a payment against a fee note that is " + status);
        }
        this.amountPaid = totalPaidToDate;
        if (balance().signum() == 0) {
            this.status = "PAID";
            this.paidAt = Instant.now();
        } else if (totalPaidToDate.signum() > 0) {
            this.status = "PARTIAL";
        }
        this.updatedAt = Instant.now();
    }

    /** A credit takes {@code amount} off what is owed. A fully credited unpaid note becomes CREDITED. */
    public void applyCredit(BigDecimal amount) {
        if (!java.util.Set.of("SENT", "PARTIAL", "OVERDUE", "PAID").contains(status))
            throw new IllegalStateException("Cannot credit a fee note that is " + status);
        this.creditedAmount = creditedAmount.add(amount);
        if (!"PAID".equals(status)) {
            if (balance().signum() == 0) this.status = amountPaid.signum() > 0 ? "PAID" : "CREDITED";
            else if ("SENT".equals(status)) this.status = "PARTIAL";
        }
        this.updatedAt = Instant.now();
    }

    public void cancel() {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only a draft can be cancelled");
        this.status = "CANCELLED";
        this.cancelledAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public void markOverdue() {
        if (java.util.Set.of("SENT", "PARTIAL", "OVERDUE").contains(status)) {
            this.status    = "OVERDUE";
            this.updatedAt = Instant.now();
        }
    }

    public void writeOff(String reason) {
        this.writeOffAmount = balance();
        this.writeOffReason = reason.trim();
        this.writtenOffAt   = Instant.now();
        this.status         = "WRITTEN_OFF";
        this.updatedAt      = Instant.now();
    }

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }
}