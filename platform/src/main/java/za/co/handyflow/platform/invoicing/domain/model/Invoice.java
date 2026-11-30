package za.co.handyflow.platform.invoicing.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "invoices")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class Invoice {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value",
            column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "customer_id", nullable = true)
    private UUID customerId;

    @Column(name = "quote_id")
    private UUID quoteId;

    @Column(name = "invoice_number", nullable = false)
    private String invoiceNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InvoiceStatus status;

    private String title;
    private String notes;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "vat_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal vatTotal;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal total;

    @Column(name = "amount_paid", nullable = false, precision = 15, scale = 2)
    private BigDecimal amountPaid = BigDecimal.ZERO;

    @Column(nullable = false)
    private String currency = "ZAR";

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL,
            orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("sortOrder ASC")
    private List<InvoiceLineItem> lineItems = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "deleted_by")
    private UUID deletedBy;

    @Column(name = "walkin_client_name")
    private String walkinClientName;

    @Column(name = "walkin_client_email")
    private String walkinClientEmail;

    @Column(name = "walkin_client_phone")
    private String walkinClientPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_type", nullable = false)
    private InvoiceType invoiceType = InvoiceType.STANDARD;

    /**
     * For RECURRING_INSTANCE invoices — links back to the schedule that created
     * this invoice.  Null for STANDARD and RETAINER invoices.
     */
    @Column(name = "recurring_schedule_id")
    private UUID recurringScheduleId;

    /**
     * The minimum hours the client must pay for upfront before machine release.
     * Only populated for RETAINER invoices.
     */
    @Column(name = "committed_hours", precision = 10, scale = 2)
    private BigDecimal committedHours;

    /** Rate charged per hour.  committedHours × ratePerHour = initial retainer amount. */
    @Column(name = "rate_per_hour", precision = 12, scale = 2)
    private BigDecimal ratePerHour;

    /**
     * Actual hours consumed so far (logged via POST /invoices/{id}/hours).
     * Starts at 0; when hoursConsumed > committedHours the invoice becomes
     * RETAINER_OVERAGE and a reconciliation invoice should be raised.
     */
    @Column(name = "hours_consumed", precision = 10, scale = 2)
    private BigDecimal hoursConsumed = BigDecimal.ZERO;

    @Column(name = "credit_amount", nullable = false)
    private BigDecimal creditAmount = BigDecimal.ZERO;

    /** Finance patch F8: credit notes applied to this invoice. balance = total - amountPaid - creditedAmount. */
    @Column(name = "credited_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditedAmount = BigDecimal.ZERO;

    /** Bad debt written off (VAT inclusive); balance = total - amountPaid - creditedAmount - writtenOffAmount. */
    @Column(name = "written_off_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal writtenOffAmount = BigDecimal.ZERO;

    /** Money recovered on what was written off. Does not reopen the invoice: it is income, tracked on the write-off. */
    @Column(name = "written_off_recovered", nullable = false, precision = 15, scale = 2)
    private BigDecimal writtenOffRecovered = BigDecimal.ZERO;

    /** The customer's own reference for this invoice (their purchase order number); printed as "Your reference". */
    @Column(name = "customer_reference", length = 100)
    private String customerReference;

    @Column(name = "walkin_client_address", length = 500)
    private String walkinClientAddress;

    @Column(name = "walkin_client_vat_number", length = 20)
    private String walkinClientVatNumber;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "voided_by")
    private UUID voidedBy;

    @Column(name = "void_reason", length = 500)
    private String voidReason;

    @Column(name = "overdue_reminder_stage")
    private Integer overdueReminderStage;

    @Column(name = "last_overdue_reminder_sent_at")
    private Instant lastOverdueReminderSentAt;

    @Version
    private Long version;

    public static Invoice createFromQuote(
            TenantId tenantId,
            UUID customerId,
            UUID quoteId,
            String invoiceNumber,
            java.math.BigDecimal subtotal,
            java.math.BigDecimal vatTotal,
            java.math.BigDecimal total,
            String walkinClientName,
            String walkinClientEmail,
            String walkinClientPhone
    ) {
        var inv = new Invoice();
        inv.id               = java.util.UUID.randomUUID();
        inv.tenantId         = tenantId;
        inv.customerId       = customerId;
        inv.quoteId          = quoteId;
        inv.invoiceNumber    = invoiceNumber;
        inv.invoiceType      = InvoiceType.STANDARD;
        inv.subtotal         = subtotal;
        inv.vatTotal         = vatTotal;
        inv.total            = total;
        inv.amountPaid       = java.math.BigDecimal.ZERO;
        inv.creditAmount     = java.math.BigDecimal.ZERO;
        inv.hoursConsumed    = java.math.BigDecimal.ZERO;
        inv.status           = InvoiceStatus.DRAFT;
        inv.currency         = "ZAR";
        inv.walkinClientName  = walkinClientName;
        inv.walkinClientEmail = walkinClientEmail;
        inv.walkinClientPhone = walkinClientPhone;
        inv.createdAt        = java.time.Instant.now();
        inv.updatedAt        = java.time.Instant.now();
        return inv;
    }

    public void addLineItem(InvoiceLineItem item) {
        this.lineItems.add(item);
    }

    public void issue(LocalDate dueDate) {
        this.status = InvoiceStatus.ISSUED;
        this.issuedAt = Instant.now();
        this.dueDate = dueDate;
        this.updatedAt = Instant.now();
    }

    /** What is still owed (finance patch F8): total less payments allocated and credit notes applied; never below zero. */
    public BigDecimal getBalanceDue() {
        return za.co.handyflow.platform.invoicing.application.internal.WriteOffRules.outstanding(total, amountPaid, creditedAmount, writtenOffAmount);
    }

    /** Takes the invoice back as if it had not been issued. It keeps its number; the rules in VoidRules say when this is allowed. */
    public void voidInvoice(UUID by, String reason) {
        this.status = InvoiceStatus.CANCELLED;
        this.voidedAt = Instant.now();
        this.voidedBy = by;
        this.voidReason = reason;
        this.updatedAt = Instant.now();
    }

    public BigDecimal getWrittenOffAmount() { return writtenOffAmount != null ? writtenOffAmount : BigDecimal.ZERO; }

    public BigDecimal getWrittenOffRecovered() { return writtenOffRecovered != null ? writtenOffRecovered : BigDecimal.ZERO; }

    /** An approved write-off: what is owed goes down; with nothing left the invoice is WRITTEN_OFF. */
    public void applyWriteOff(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) return;
        this.writtenOffAmount = getWrittenOffAmount().add(amount);
        resettleWithWriteOff();
    }

    /** A write-off undone (only while its VAT period is open): the debt is owed again and the status is worked out again. */
    public void undoWriteOff(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) return;
        this.writtenOffAmount = getWrittenOffAmount().subtract(amount).max(BigDecimal.ZERO);
        if (status == InvoiceStatus.WRITTEN_OFF) {
            // Back to what the payments and credits alone say, else issued (the overdue sweep puts OVERDUE back).
            String settled = za.co.handyflow.platform.invoicing.application.internal.ReceiptRules.settledStatus(total, amountPaid, creditedAmount);
            this.status = settled != null ? InvoiceStatus.valueOf(settled) : InvoiceStatus.ISSUED;
        }
        resettleWithWriteOff();
    }

    /** Money recovered on a written-off debt. */
    public void recordWriteOffRecovery(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) return;
        this.writtenOffRecovered = getWrittenOffRecovered().add(amount);
        this.updatedAt = Instant.now();
    }

    private void resettleWithWriteOff() {
        if (status != InvoiceStatus.CANCELLED && status != InvoiceStatus.DRAFT) {
            String after = za.co.handyflow.platform.invoicing.application.internal.WriteOffRules.statusAfter(status.name(), getBalanceDue(), getWrittenOffAmount());
            this.status = InvoiceStatus.valueOf(after);
        }
        this.updatedAt = Instant.now();
    }

    /**
     * Settles part of this invoice with money from a receipt (finance patch F8). Never more than it still owes; money beyond
     * that stays on the customer's account as credit.
     */
    public void allocatePayment(BigDecimal amount, Instant paidAt) {
        if (status == InvoiceStatus.CANCELLED) throw new IllegalStateException("Cannot settle a cancelled invoice");
        if (status == InvoiceStatus.DRAFT) throw new IllegalStateException("Issue the invoice before settling it");
        if (amount.compareTo(getBalanceDue().add(new BigDecimal("0.005"))) > 0)
            throw new IllegalStateException("R " + amount + " is more than the R " + getBalanceDue() + " invoice "
                    + invoiceNumber + " still owes");
        this.amountPaid = (this.amountPaid == null ? BigDecimal.ZERO : this.amountPaid).add(amount);
        this.paidAt     = paidAt;
        resettle();
    }

    /** Applies (part of) a credit note to this invoice (finance patch F8). */
    public void applyCredit(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) return;
        this.creditedAmount = (this.creditedAmount == null ? BigDecimal.ZERO : this.creditedAmount).add(amount);
        resettle();
    }

    private void resettle() {
        String settled = za.co.handyflow.platform.invoicing.application.internal.ReceiptRules.settledStatus(total, amountPaid, creditedAmount);
        if (settled != null && status != InvoiceStatus.CANCELLED && status != InvoiceStatus.DRAFT) {
            this.status = InvoiceStatus.valueOf(settled);
            this.creditAmount = BigDecimal.ZERO;
        }
        if (getWrittenOffAmount().signum() > 0) {
            // Part written off and the rest paid or credited: nothing owed, and the invoice stays WRITTEN_OFF.
            this.status = InvoiceStatus.valueOf(za.co.handyflow.platform.invoicing.application.internal.WriteOffRules.statusAfter(
                    status.name(), getBalanceDue(), getWrittenOffAmount()));
        }
        this.updatedAt = Instant.now();
    }

    /** @deprecated finance patch F8: payments go through receipts and {@link #allocatePayment}; kept for older callers. */
    @Deprecated
    public void recordPayment(BigDecimal amount, Instant paidAt) {
        if (status == InvoiceStatus.CANCELLED) {
            throw new IllegalStateException("Cannot record payment on a cancelled invoice");
        }
        // Always accumulate — supports multiple partial payments
        this.amountPaid = (this.amountPaid == null ? BigDecimal.ZERO : this.amountPaid).add(amount);
        this.paidAt     = paidAt;

        int cmp = this.amountPaid.compareTo(this.total);

        if (cmp < 0) {
            this.status      = InvoiceStatus.PARTIALLY_PAID;
            this.creditAmount = BigDecimal.ZERO;
        } else if (cmp == 0) {
            this.status      = InvoiceStatus.PAID;
            this.creditAmount = BigDecimal.ZERO;
        } else {
            // amountPaid > total
            this.status       = InvoiceStatus.OVERPAID;
            this.creditAmount = this.amountPaid.subtract(this.total);
        }
    }

    public void markIssued(LocalDate dueDate) {
        if (this.status == InvoiceStatus.DRAFT) {
            this.status = InvoiceStatus.ISSUED;
            this.issuedAt = Instant.now();
            this.dueDate = dueDate;
            this.updatedAt = Instant.now();
        }
    }

    /**
     * Creates an upfront / retainer invoice.
     *
     * The initial total is committedHours × ratePerHour (+ VAT).
     * Line items are added separately (one line for the committed hours block
     * is conventional, but callers can add more).
     */
    public static Invoice createRetainer(
            TenantId tenantId,
            UUID customerId,
            String invoiceNumber,
            String title,
            java.math.BigDecimal committedHours,
            java.math.BigDecimal ratePerHour,
            String walkinClientName,
            String walkinClientEmail,
            String walkinClientPhone
    ) {
        var inv = new Invoice();
        inv.id               = java.util.UUID.randomUUID();
        inv.tenantId         = tenantId;
        inv.customerId       = customerId;
        inv.invoiceNumber    = invoiceNumber;
        inv.title            = title;
        inv.invoiceType      = InvoiceType.RETAINER;
        inv.committedHours   = committedHours;
        inv.ratePerHour      = ratePerHour;
        inv.hoursConsumed    = java.math.BigDecimal.ZERO;
        inv.creditAmount     = java.math.BigDecimal.ZERO;
        inv.amountPaid       = java.math.BigDecimal.ZERO;
        inv.subtotal         = java.math.BigDecimal.ZERO;
        inv.vatTotal         = java.math.BigDecimal.ZERO;
        inv.total            = java.math.BigDecimal.ZERO;
        inv.status           = InvoiceStatus.DRAFT;
        inv.currency         = "ZAR";
        inv.walkinClientName  = walkinClientName;
        inv.walkinClientEmail = walkinClientEmail;
        inv.walkinClientPhone = walkinClientPhone;
        inv.createdAt        = java.time.Instant.now();
        inv.updatedAt        = java.time.Instant.now();
        return inv;
    }

    /**
     * A plain STANDARD invoice in DRAFT, built by another module through InvoicingFacade. It is never issued here: a
     * person reviews the draft in Invoicing and issues it. Totals are calculated from the lines.
     */
    public static Invoice createDraft(TenantId tenantId, UUID customerId, String invoiceNumber, String title,
                                      String notes, java.time.LocalDate dueDate) {
        var inv = new Invoice();
        inv.id            = java.util.UUID.randomUUID();
        inv.tenantId      = tenantId;
        inv.customerId    = customerId;
        inv.invoiceNumber = invoiceNumber;
        inv.title         = title;
        inv.notes         = notes;
        inv.dueDate       = dueDate;
        inv.invoiceType   = InvoiceType.STANDARD;
        inv.hoursConsumed = java.math.BigDecimal.ZERO;
        inv.creditAmount  = java.math.BigDecimal.ZERO;
        inv.amountPaid    = java.math.BigDecimal.ZERO;
        inv.subtotal      = java.math.BigDecimal.ZERO;
        inv.vatTotal      = java.math.BigDecimal.ZERO;
        inv.total         = java.math.BigDecimal.ZERO;
        inv.status        = InvoiceStatus.DRAFT;
        inv.currency      = "ZAR";
        inv.createdAt     = java.time.Instant.now();
        inv.updatedAt     = java.time.Instant.now();
        return inv;
    }

    /** Factory for invoices spawned by a recurring schedule. */
    public static Invoice createFromSchedule(
            TenantId tenantId,
            UUID customerId,
            UUID scheduleId,
            String invoiceNumber,
            String title,
            java.math.BigDecimal subtotal,
            java.math.BigDecimal vatTotal,
            java.math.BigDecimal total,
            String walkinClientName,
            String walkinClientEmail,
            String walkinClientPhone
    ) {
        var inv = new Invoice();
        inv.id                  = java.util.UUID.randomUUID();
        inv.tenantId            = tenantId;
        inv.customerId          = customerId;
        inv.recurringScheduleId = scheduleId;
        inv.invoiceNumber       = invoiceNumber;
        inv.title               = title;
        inv.invoiceType         = InvoiceType.RECURRING_INSTANCE;
        inv.subtotal            = subtotal;
        inv.vatTotal            = vatTotal;
        inv.total               = total;
        inv.amountPaid          = java.math.BigDecimal.ZERO;
        inv.creditAmount        = java.math.BigDecimal.ZERO;
        inv.hoursConsumed       = java.math.BigDecimal.ZERO;
        inv.status              = InvoiceStatus.DRAFT;
        inv.currency            = "ZAR";
        inv.walkinClientName    = walkinClientName;
        inv.walkinClientEmail   = walkinClientEmail;
        inv.walkinClientPhone   = walkinClientPhone;
        inv.createdAt           = java.time.Instant.now();
        inv.updatedAt           = java.time.Instant.now();
        return inv;
    }

// ── Hours logging behaviour ───────────────────────────────────────────────────

    /**
     * Log consumed hours against a retainer invoice.
     * Returns true if this tips the invoice into overage (consumed > committed).
     */
    public boolean logHours(BigDecimal hours) {
        if (invoiceType != InvoiceType.RETAINER) {
            throw new IllegalStateException("Cannot log hours on a non-retainer invoice");
        }
        this.hoursConsumed = this.hoursConsumed.add(hours);
        return committedHours != null && hoursConsumed.compareTo(committedHours) > 0;
    }

    public BigDecimal getRemainingHours() {
        if (committedHours == null) return BigDecimal.ZERO;
        return committedHours.subtract(hoursConsumed).max(BigDecimal.ZERO);
    }

    public boolean isOverage() {
        return committedHours != null && hoursConsumed.compareTo(committedHours) > 0;
    }

    // ── Totals recalculation ──────────────────────────────────────────────────

    /**
     * Rewrites a draft's header and takes every line off, so the caller can add the new set and save once. Only a draft can
     * be edited: once issued the invoice is a tax document and changes go through a credit note.
     */
    /** Sets the customer's reference; allowed only while the invoice is a draft. Blank clears it. */
    public void setCustomerReference(String reference) {
        if (status != InvoiceStatus.DRAFT) throw new IllegalStateException("Only a draft invoice can be edited");
        String r = reference == null ? "" : reference.replaceAll("\\s+", " ").trim();
        this.customerReference = r.isEmpty() ? null : r;
        this.updatedAt = java.time.Instant.now();
    }

    /**
     * Sets a walk-in customer's address and VAT number. Unlike the other fields this is allowed after the invoice is issued: it changes who the
     * document is addressed to, not what is owed. Blank clears a value. Only for a walk-in, and not for a cancelled invoice.
     */
    public void updateClientDetails(String address, String vatNumber) {
        if (customerId != null) throw new IllegalStateException("This invoice is for a customer record; change the details on the customer");
        if (status == InvoiceStatus.CANCELLED) throw new IllegalStateException("A cancelled invoice cannot be changed");
        String a = address == null ? "" : address.replaceAll("[ \\t]+", " ").replaceAll("\\s*\\R\\s*", "\n").trim();
        String v = vatNumber == null ? "" : vatNumber.replace(" ", "").trim();
        this.walkinClientAddress = a.isEmpty() ? null : a;
        this.walkinClientVatNumber = v.isEmpty() ? null : v;
        this.updatedAt = java.time.Instant.now();
    }

    /** Sets a walk-in customer's address; allowed only while the invoice is a draft, and only for a walk-in. Blank clears it. */
    public void setWalkinClientAddress(String address) {
        if (status != InvoiceStatus.DRAFT) throw new IllegalStateException("Only a draft invoice can be edited");
        String a = address == null || customerId != null ? "" : address.replaceAll("[ \\t]+", " ").replaceAll("\\s*\\R\\s*", "\n").trim();
        this.walkinClientAddress = a.isEmpty() ? null : a;
        this.updatedAt = java.time.Instant.now();
    }

    public void editDraft(UUID customerId, String title, String notes,
                          String walkinClientName, String walkinClientEmail, String walkinClientPhone) {
        if (status != InvoiceStatus.DRAFT) {
            throw new IllegalStateException("Only a draft invoice can be edited");
        }
        this.customerId = customerId;
        this.title = title;
        this.notes = notes;
        this.walkinClientName = customerId == null ? walkinClientName : null;
        this.walkinClientEmail = customerId == null ? walkinClientEmail : null;
        this.walkinClientPhone = customerId == null ? walkinClientPhone : null;
        this.lineItems.clear();
        recalculateTotals();
        this.updatedAt = java.time.Instant.now();
    }

    /**
     * Recomputes subtotal, vatTotal, and total from the current line items.
     *
     * WHY a manual recalculate rather than @Formula or @Transient computed fields?
     * Line items are added one at a time and the invoice is saved once after all
     * items are attached.  Computed DB formulas would require a flush/reload cycle
     * after every addLineItem() call.  Explicit recalculation keeps the entity
     * self-contained and testable without a DB round-trip.
     */
    public void recalculateTotals() {
        this.subtotal = lineItems.stream()
                .map(InvoiceLineItem::getLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        this.vatTotal = lineItems.stream()
                .map(InvoiceLineItem::getVatAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        this.total = this.subtotal.add(this.vatTotal);
    }

    public BigDecimal getCreditAmount() {
        return creditAmount != null ? creditAmount : BigDecimal.ZERO;
    }

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }

    /**
     * Called by the nightly overdue-detection job. Only ISSUED/PARTIALLY_PAID
     * invoices can become OVERDUE — PAID/OVERPAID/CANCELLED/DRAFT are all
     * terminal or not-yet-billable states this doesn't apply to.
     */
    public void markOverdue() {
        if (this.status == InvoiceStatus.ISSUED || this.status == InvoiceStatus.PARTIALLY_PAID) {
            this.status = InvoiceStatus.OVERDUE;
            this.updatedAt = Instant.now();
        }
    }

    /**
     * Escalating overdue reminders — thresholds are days-overdue, ascending.
     * WHY a method here instead of hardcoding the schedule in the scheduler?
     * "Which threshold applies" is a fact about this invoice's own reminder
     * history (overdueReminderStage), so the decision belongs on the entity,
     * the same way markOverdue() and recordPayment() encapsulate their own
     * state transitions. The scheduler decides *when* to ask; the entity
     * decides *what the answer is*.
     *
     * Returns the highest threshold that is <= daysOverdue AND strictly
     * greater than whatever was last sent — i.e. "the next escalation step
     * we haven't sent yet, if we've reached it." Returns null if no new
     * threshold has been crossed (so the caller sends nothing).
     */
    public Integer nextOverdueReminderThreshold(int daysOverdue, int[] ascendingThresholds) {
        Integer candidate = null;
        for (int threshold : ascendingThresholds) {
            if (threshold <= daysOverdue
                    && (overdueReminderStage == null || threshold > overdueReminderStage)) {
                candidate = threshold; // keep the highest qualifying one
            }
        }
        return candidate;
    }

    public void recordOverdueReminderSent(int thresholdDays, Instant sentAt) {
        this.overdueReminderStage = thresholdDays;
        this.lastOverdueReminderSentAt = sentAt;
    }
}
