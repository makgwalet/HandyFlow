package za.co.handyflow.platform.ap.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.ap.domain.ApPaymentRules;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "ap_bills")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class ApBill {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "supplier_id")
    private UUID supplierId;

    @Column(name = "supplier_name", nullable = false)
    private String supplierName;

    @Column(name = "bill_number", nullable = false)
    private String billNumber;

    @Column(name = "bill_date",   nullable = false) private LocalDate billDate;
    @Column(name = "due_date",    nullable = false) private LocalDate dueDate;
    @Column(nullable = false)                        private String   category = "OTHER";
    @Column(nullable = false)                        private String   description;

    @Column(nullable = false, precision = 15, scale = 2) private BigDecimal amount;
    @Column(name = "vat_amount",   nullable = false, precision = 15, scale = 2) private BigDecimal vatAmount   = BigDecimal.ZERO;
    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2) private BigDecimal totalAmount;
    @Column(nullable = false)                                                    private String     currency    = "ZAR";

    @Column(nullable = false) private String status = "DRAFT";

    // Accounting links
    @Column(name = "journal_entry_id")   private UUID journalEntryId;
    @Column(name = "payment_journal_id") private UUID paymentJournalId;

    // Evidence
    @Column(name = "attachment_url")  private String attachmentUrl;
    @Column(name = "attachment_name") private String attachmentName;

    // FIX (Supply Chain -> AP hand-off, product owner's own explicit
    // design): null for the vast majority of bills, which are entered
    // directly into AP. Set only when this bill was created from a
    // matched ScSupplierInvoice — see that entity's own apBillId field
    // for the reverse link, and ApFacade.createBillFromSupplyChainInvoice()
    // for where both sides get set together, atomically.
    @Column(name = "source_type")      private String sourceType;
    @Column(name = "source_reference") private String sourceReference;
    @Column(name = "pop_url")         private String popUrl;
    @Column(name = "pop_name")        private String popName;
    @Column(name = "pop_uploaded_at") private Instant popUploadedAt;
    @Column(name = "pop_uploaded_by") private UUID    popUploadedBy;

    // Finance patch F10: balance = totalAmount - paidAmount - creditedAmount.
    @Column(name = "paid_amount",     nullable = false, precision = 15, scale = 2) private BigDecimal paidAmount     = BigDecimal.ZERO;
    @Column(name = "credited_amount", nullable = false, precision = 15, scale = 2) private BigDecimal creditedAmount = BigDecimal.ZERO;

    // Payment
    @Column(name = "paid_at")      private Instant paidAt;
    @Column(name = "paid_by")      private UUID    paidBy;
    @Column(name = "payment_ref")  private String  paymentRef;
    @Column(name = "batch_id")     private UUID    batchId;

    private String notes;

    @Column(name = "rejection_reason") private String rejectionReason;

    // NEW: idempotency flag for the bill-due-soon reminder scheduler —
    // see migration comment for why this needs to exist at all.
    @Column(name = "due_soon_reminder_sent_at") private Instant dueSoonReminderSentAt;

    // NEW: maker-checker tracking for the amount-threshold second-approval
    // rule. Only ever set for bills that actually crossed the threshold —
    // stays null for the normal single-step approval path.
    @Column(name = "first_approved_by") private UUID    firstApprovedBy;
    @Column(name = "first_approved_at") private Instant firstApprovedAt;

    @Column(name = "project_id")             private UUID projectId;
    @Column(name = "project_budget_line_id") private UUID projectBudgetLineId;

    // V1548. For an approved bill two people: who asked and who agreed.
    @Column(name = "cancel_reason")     private String  cancelReason;
    @Column(name = "cancel_asked_by")   private UUID    cancelAskedBy;
    @Column(name = "cancel_asked_at")   private Instant cancelAskedAt;
    @Column(name = "cancelled_by")      private UUID    cancelledBy;
    @Column(name = "cancelled_at")      private Instant cancelledAt;
    @Column(name = "cancel_journal_id") private UUID    cancelJournalId;

    @Column(name = "created_by") private UUID    createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;
    @Column(name = "deleted_at") private Instant deletedAt;

    @Version private Long version;

    // ── Factory ───────────────────────────────────────────────────────────────

    public static ApBill create(TenantId tenantId, UUID supplierId, String supplierName,
                                String billNumber, LocalDate billDate, LocalDate dueDate,
                                String category, String description,
                                BigDecimal amount, BigDecimal vatAmount,
                                String attachmentUrl, String attachmentName,
                                String notes, UUID createdBy) {
        ApBill b         = new ApBill();
        b.tenantId       = tenantId;
        b.supplierId     = supplierId;
        b.supplierName   = supplierName;
        b.billNumber     = billNumber;
        b.billDate       = billDate;
        b.dueDate        = dueDate;
        b.category       = category != null ? category : "OTHER";
        b.description    = description;
        b.amount         = amount;
        b.vatAmount      = vatAmount != null ? vatAmount : BigDecimal.ZERO;
        b.totalAmount    = amount.add(b.vatAmount);
        b.attachmentUrl  = attachmentUrl;
        b.attachmentName = attachmentName;
        b.notes          = notes;
        b.createdBy      = createdBy;
        b.status         = "DRAFT";
        b.createdAt      = Instant.now();
        b.updatedAt      = Instant.now();
        return b;
    }

    /**
     * FIX (Supply Chain -> AP hand-off): a dedicated factory rather than
     * widening the general create() signature above with two more
     * parameters every other caller would have to pass null for — this
     * is the specialized case (a bill created FROM a matched
     * ScSupplierInvoice, not entered directly), so it gets its own
     * entry point. Still starts at DRAFT — the hand-off does not
     * auto-approve the bill; AP's own normal approval workflow takes it
     * from here, matching the product owner's own "AP owns payment
     * lifecycle from here" instruction exactly.
     */
    public static ApBill createFromSupplyChain(TenantId tenantId, String supplierName,
                                               String billNumber, LocalDate billDate, LocalDate dueDate,
                                               BigDecimal amount, BigDecimal vatAmount,
                                               String sourceReference, UUID createdBy) {
        // category deliberately "OTHER" — confirmed BillsTab.tsx/
        // RecurringBillsTab.tsx's own fixed CATEGORIES list doesn't
        // include anything for procurement-sourced bills, and inventing
        // an unrecognized category string here would display oddly in
        // the existing category badge/filter UI. "OTHER" is the
        // established, already-supported fallback — a dedicated
        // category can be added to that frontend list later if
        // hand-off volume ever warrants visually distinguishing these.
        // No supplier id: ap_bills.supplier_id points at customers, so a Supply Chain supplier there was refused by the database and no bill was ever made.
        // The supplier is found through the invoice that holds this bill (sc_supplier_invoices.ap_bill_id). See docs/ap/SUPPLIER_RECORDS.md.
        ApBill b = create(tenantId, null, supplierName, billNumber, billDate, dueDate,
                "OTHER", "Supplier invoice via Supply Chain — " + sourceReference,
                amount, vatAmount, null, null, null, createdBy);
        b.sourceType      = "SUPPLY_CHAIN";
        b.sourceReference = sourceReference;
        return b;
    }

    /**
     * A bill handed over from another module (e.g. FUEL). Same rules as the Supply Chain hand-off: DRAFT, with the category the source module names
     * (FUEL for fuel, so it posts to the fuel expense account). AP's own approval and payment flow takes over. supplierId stays null: it references CRM customers, not the source module's supplier.
     */
    public static ApBill createFromSource(TenantId tenantId, String sourceType, String category, String supplierName, String billNumber,
                                          LocalDate billDate, LocalDate dueDate, BigDecimal amount, BigDecimal vatAmount,
                                          String description, String sourceReference, UUID createdBy) {
        ApBill b = create(tenantId, null, supplierName, billNumber, billDate, dueDate,
                category, description, amount, vatAmount, null, null, null, createdBy);
        b.sourceType      = sourceType;
        b.sourceReference = sourceReference;
        return b;
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    public void approve(UUID journalEntryId) {
        if (!"DRAFT".equals(status) && !"OVERDUE".equals(status) && !"SECOND_APPROVAL".equals(status))
            throw new IllegalStateException("Only DRAFT, OVERDUE, or SECOND_APPROVAL bills can be approved");
        this.status         = "APPROVED";
        this.journalEntryId = journalEntryId;
        this.updatedAt      = Instant.now();
    }

    /**
     * Changes a bill that is not approved. Empty means: as it was. Returns what changed, old value first; empty when nothing did.
     */
    public java.util.Map<String, List<String>> edit(String supplierName, String billNumber, LocalDate billDate, LocalDate dueDate, String category, String description,
                                                    BigDecimal amount, BigDecimal vatAmount, String notes) {
        if (!"DRAFT".equals(status) && !"REJECTED".equals(status)) throw new IllegalStateException("Only DRAFT or REJECTED bills can be edited");
        java.util.Map<String, List<String>> changes = new java.util.LinkedHashMap<>();
        this.supplierName = changed(changes, "supplierName", this.supplierName, supplierName);
        this.billNumber   = changed(changes, "billNumber", this.billNumber, billNumber);
        this.billDate     = changed(changes, "billDate", this.billDate, billDate);
        this.dueDate      = changed(changes, "dueDate", this.dueDate, dueDate);
        this.category     = changed(changes, "category", this.category, category);
        this.description  = changed(changes, "description", this.description, description);
        this.amount       = changed(changes, "amount", this.amount, amount);
        this.vatAmount    = changed(changes, "vatAmount", this.vatAmount, vatAmount);
        this.notes        = changed(changes, "notes", this.notes, notes);
        if (changes.isEmpty()) return changes;
        this.totalAmount  = this.amount.add(this.vatAmount);
        this.updatedAt    = Instant.now();
        return changes;
    }

    private static <T> T changed(java.util.Map<String, List<String>> changes, String field, T was, T now) {
        if (now == null || now.equals(was) || now instanceof BigDecimal n && was instanceof BigDecimal w && n.compareTo(w) == 0) return was;
        changes.put(field, java.util.Arrays.asList(text(was), text(now)));
        return now;
    }

    private static String text(Object value) { return value == null ? null : value instanceof BigDecimal n ? n.toPlainString() : value.toString(); }

    /** Waiting for an approval: nothing is in the ledger yet, so it can still be rejected. */
    public boolean isWaitingForApproval() { return ("DRAFT".equals(status) || "SECOND_APPROVAL".equals(status)) && journalEntryId == null; }

    /**
     * FIX: backlog 1.1b — genuinely new status, distinct from the
     * existing cancel() action. A rejection means an approver actively
     * reviewed this bill and said no — different from CANCELLED, which
     * covers unrelated reasons (duplicate entry, wrong supplier). Not for an approved bill, also not when that is overdue: it is in the ledger.
     */
    public void reject(String reason) {
        if (!isWaitingForApproval())
            throw new IllegalStateException("Only a bill that waits for approval can be rejected");
        this.status = "REJECTED";
        this.rejectionReason = reason;
        this.updatedAt = Instant.now();
    }

    /**
     * FIX: backlog 1.1b — your confirmed decision: a rejected bill is
     * editable and resubmittable, not terminal. Called once the bill
     * has actually been edited and is being sent back through approval
     * — moves it back to DRAFT (the same starting state a brand-new
     * bill uses) and clears the stale rejection reason, since it no
     * longer describes the bill as it now stands.
     */
    public void backToDraftForResubmission() {
        if (!"REJECTED".equals(status))
            throw new IllegalStateException("Only a REJECTED bill can be resubmitted");
        this.status = "DRAFT";
        this.rejectionReason = null;
        this.updatedAt = Instant.now();
    }

    // First step of the maker-checker flow for bills above the approval
    // threshold — records who gave the first approval and moves the bill
    // into a holding status. Deliberately does NOT post a journal entry;
    // that only happens once approve() is called by a second, different
    // person. See ApService.approveBill() for the threshold check and the
    // "must be a different person" enforcement — this method only handles
    // the state transition itself.
    public void requestSecondApproval(UUID approvedBy) {
        if (!"DRAFT".equals(status) && !"OVERDUE".equals(status))
            throw new IllegalStateException("Only DRAFT or OVERDUE bills can be submitted for approval");
        this.status           = "SECOND_APPROVAL";
        this.firstApprovedBy  = approvedBy;
        this.firstApprovedAt  = Instant.now();
        this.updatedAt        = Instant.now();
    }

    /** What this bill still owes: total less payments and supplier credit notes; never below zero. */
    public BigDecimal getBalance() {
        return ApPaymentRules.balance(totalAmount, paidAmount, creditedAmount);
    }

    /**
     * Finance patch F10: records a payment of {@code amount} (part or all of the balance). The bill is PAID when nothing is
     * left, otherwise PARTIALLY_PAID. The journal, reference and payer are those of the latest payment.
     */
    public void applyPayment(BigDecimal amount, UUID paymentJournalId, String paymentRef, UUID paidBy) {
        if (!ApPaymentRules.payable(status))
            throw new IllegalStateException("Only approved, overdue or part-paid bills can be paid - this bill is " + status);
        if (ApPaymentRules.money(amount).signum() <= 0)
            throw new IllegalStateException("A payment must be more than zero");
        this.paidAmount         = ApPaymentRules.money(paidAmount).add(ApPaymentRules.money(amount));
        this.paymentJournalId   = paymentJournalId;
        this.paymentRef         = paymentRef;
        this.paidBy             = paidBy;
        this.paidAt             = Instant.now();
        settle();
    }

    /** Finance patch F10: a supplier credit note of {@code amount} reduces what this bill owes. */
    public void applyCredit(BigDecimal amount) {
        if (!ApPaymentRules.payable(status))
            throw new IllegalStateException("Only approved, overdue or part-paid bills can be credited - this bill is " + status);
        if (ApPaymentRules.money(amount).signum() <= 0) return;
        this.creditedAmount = ApPaymentRules.money(creditedAmount).add(ApPaymentRules.money(amount));
        settle();
    }

    private void settle() {
        String next = ApPaymentRules.settledStatus(totalAmount, paidAmount, creditedAmount);
        if (next != null) this.status = next;
        this.updatedAt = Instant.now();
    }

    // KNOWN LIMITATION, not an oversight: only APPROVED bills get marked
    // OVERDUE. A bill stuck in SECOND_APPROVAL past its due date
    // will NOT show as overdue. Extending this to cover that status too
    // was considered and deliberately not done — markOverdue() would need
    // to transition SECOND_APPROVAL -> OVERDUE, but approve()'s
    // logic distinguishes "needs first approval" (DRAFT/OVERDUE) from
    // "needs second approval" (SECOND_APPROVAL) by status alone.
    // If an overdue SECOND_APPROVAL bill silently became OVERDUE,
    // the next approve() call would treat it as needing a FIRST approval
    // again, losing the fact it already got one — a real state-loss bug,
    // not a small gap. Fixing this properly needs the two concerns
    // (overdue-ness, approval-stage) to stop being conflated into one
    // status field, which is a bigger change than this pass.
    public void markOverdue() { markOverdue(LocalDate.now()); }

    /** {@code today} is the company's business day. */
    public void markOverdue(LocalDate today) {
        if ("APPROVED".equals(status) && today.isAfter(dueDate)) {
            this.status    = "OVERDUE";
            this.updatedAt = Instant.now();
        }
    }

    /** Charge to a project and one of its budget lines, or (both null) to none. */
    public void assignProject(UUID projectId, UUID budgetLineId) {
        this.projectId = projectId;
        this.projectBudgetLineId = budgetLineId;
        this.updatedAt = Instant.now();
    }

    /** An approved bill is cancelled by two people: this is the first, with the reason. Until the second decides it is neither paid nor put in a batch. */
    public void askToCancel(UUID by, String reason) {
        this.cancelReason  = reason;
        this.cancelAskedBy = by;
        this.cancelAskedAt = Instant.now();
        this.updatedAt     = Instant.now();
    }

    /** The bill stays as it is after all. */
    public void keepAfterAll() {
        this.cancelReason  = null;
        this.cancelAskedBy = null;
        this.cancelAskedAt = null;
        this.updatedAt     = Instant.now();
    }

    public boolean isCancelWaiting() { return cancelAskedAt != null && !"CANCELLED".equals(status); }

    /** @param reversalJournal the journal that took the approval back, or null when there was none */
    public void cancel(UUID by, String reason, UUID reversalJournal) {
        this.status          = "CANCELLED";
        this.cancelReason    = reason;
        this.cancelledBy     = by;
        this.cancelledAt     = Instant.now();
        this.cancelJournalId = reversalJournal;
        this.updatedAt       = Instant.now();
    }

    public void assignToBatch(UUID batchId) {
        this.batchId   = batchId;
        this.updatedAt = Instant.now();
    }

    public void removeFromBatch() {
        this.batchId   = null;
        this.updatedAt = Instant.now();
    }

    public void markDueSoonReminderSent() {
        this.dueSoonReminderSentAt = Instant.now();
    }

    // ── Evidence upload ───────────────────────────────────────────────────────

    public void uploadAttachment(String url, String name) {
        this.attachmentUrl  = url;
        this.attachmentName = name;
        this.updatedAt      = Instant.now();
    }

    public void uploadPop(String url, String name, UUID uploadedBy) {
        this.popUrl         = url;
        this.popName        = name;
        this.popUploadedBy  = uploadedBy;
        this.popUploadedAt  = Instant.now();
        this.updatedAt      = Instant.now();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    public boolean isOverdue() { return isOverdue(LocalDate.now()); }

    public boolean isOverdue(LocalDate today) {
        return !"PAID".equals(status) && !"CANCELLED".equals(status)
                && dueDate != null && today.isAfter(dueDate);
    }

    public int daysUntilDue() { return daysUntilDue(LocalDate.now()); }

    public int daysUntilDue(LocalDate today) {
        if (dueDate == null) return 0;
        return (int) java.time.temporal.ChronoUnit.DAYS.between(today, dueDate);
    }
}