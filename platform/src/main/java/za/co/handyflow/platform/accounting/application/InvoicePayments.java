package za.co.handyflow.platform.accounting.application;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.BankAccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest.JournalLineRequest;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Money received on the invoices of a module that bills its own clients, kept as one row for each payment and posted as debit bank, credit 1100. One place for every such module; a module
 * says what it is with a {@link Biller} and keeps its own table and its own invoice.
 * <p>
 * How a module records a payment, in one transaction: {@link #lock}, load the invoice, {@link #repeated} (then stop), {@link #record}, add the amount to the invoice.
 * <p>
 * {@code handyflow.payments.post-modules} names the modules whose payments are posted. A payment remembers whether its module was on ({@code to_ledger}). One that was not is history: it is
 * never posted later, because the company may have booked it by hand from the bank statement. An approved journal corrects that.
 * <p>
 * A payment is posted after it is saved, once, by its own id. When that is not possible it is in Accounting's posting problems, and {@link #postAgain} tries again.
 */
@Slf4j
@Component
public class InvoicePayments {

    private static final String DEBTORS = "1100";

    /**
     * @param module      the module's key, also in the posting key
     * @param label       "Bookkeeping invoice"
     * @param invoices    the module's invoice table
     * @param payments    the module's payment table (see V1555)
     * @param permissions who may record and reverse; any one of them
     */
    public record Biller(String module, String label, String invoices, String payments, List<String> permissions) {}

    /** What the payment window sends. Without a bank account the payment is kept and shows in posting problems. */
    public record Received(BigDecimal amount, LocalDate paidOn, UUID bankAccountId, String method, String reference, String idempotencyKey) {}

    /** {@code ledger}: POSTED, PROBLEM (it is in posting problems), BY_HAND (a person closed that problem), NOT_POSTED (the module did not post when it was recorded) or REVERSED. */
    public record Payment(UUID id, UUID invoiceId, BigDecimal amount, LocalDate paidOn, UUID bankAccountId, String method, String reference, String recordedByName, Instant recordedAt, String ledger,
                          String reversalReason, UUID reversalRequestedBy, String reversalRequestedByName, Instant reversedAt, String reversedByName) {
        boolean reversed() { return reversedAt != null; }
    }

    /** {@code label}: the bank, the name and the last digits. {@code linked}: it has a ledger account. */
    public record BankOption(UUID id, String label, boolean linked) {}

    /** {@code posts}: a new payment goes to the ledger. {@code secondPersonAbove}: a reversal above this amount waits for a second person. */
    public record Overview(boolean posts, BigDecimal secondPersonAbove, List<BankOption> bankAccounts, List<Payment> payments) {}

    private final JdbcTemplate jdbc;
    private final AccountingFacade accounting;
    private final SeparationOfDutiesChecker duties;
    private final AuditTrailFacade trail;
    private final TransactionTemplate apart;
    private final Set<String> posting;
    private final BigDecimal secondPersonAbove;

    public InvoicePayments(JdbcTemplate jdbc, AccountingFacade accounting, SeparationOfDutiesChecker duties, AuditTrailFacade trail, PlatformTransactionManager tm,
                           @Value("${handyflow.payments.post-modules:}") String postModules, @Value("${handyflow.payments.reversal-second-person-above:0}") BigDecimal secondPersonAbove) {
        this.jdbc = jdbc;
        this.accounting = accounting;
        this.duties = duties;
        this.trail = trail;
        this.apart = new TransactionTemplate(tm);
        this.apart.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.posting = Arrays.stream(postModules.split(",")).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toUnmodifiableSet());
        this.secondPersonAbove = secondPersonAbove;
    }

    // ── Receiving ────────────────────────────────────────────────────────────────

    /** Call before loading the invoice: a second change to its payments waits here until this one is done. */
    public void lock(TenantId tenant, Biller b, UUID invoiceId) {
        jdbc.queryForList("SELECT id FROM " + b.invoices() + " WHERE tenant_id = ? AND id = ? FOR UPDATE", tenant.getValue(), invoiceId);
    }

    /** True when this very request was saved before: the same window sent twice. The same key for something else is refused. */
    public boolean repeated(TenantId tenant, Biller b, UUID invoiceId, Received r) {
        String key = blankToNull(r.idempotencyKey());
        if (key == null) throw refuse("The request has no idempotency key. Close the payment window and open it again.", HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED");
        List<Payment> before = jdbc.query(select(b) + " WHERE p.tenant_id = ? AND p.request_key = ?", ROW, b.module(), b.module(), tenant.getValue(), key);
        if (before.isEmpty()) return false;
        Payment p = before.get(0);
        if (p.invoiceId().equals(invoiceId) && r.amount() != null && p.amount().compareTo(r.amount()) == 0 && p.paidOn().equals(r.paidOn())) return true;
        throw refuse("This request was already used for another payment. Close the payment window and open it again.", HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED");
    }

    /** Checks and saves the payment, and posts it once the transaction is through. */
    public void record(TenantId tenant, Biller b, UUID invoiceId, String invoiceNumber, BigDecimal outstanding, Received r, boolean accountingOn, UUID by, String byName) {
        if (r.amount() == null || r.amount().signum() <= 0 || r.amount().stripTrailingZeros().scale() > 2) throw refuse("Enter an amount above 0, in rand and cents.", HttpStatus.BAD_REQUEST, "PAYMENT_AMOUNT");
        if (r.amount().compareTo(outstanding) > 0) throw refuse("That is more than the R" + outstanding + " still outstanding on " + invoiceNumber + ".", HttpStatus.BAD_REQUEST, "PAYMENT_TOO_HIGH");
        if (r.paidOn() == null) throw refuse("Enter the day the money was received.", HttpStatus.BAD_REQUEST, "PAYMENT_DATE_REQUIRED");
        if (r.paidOn().isAfter(LocalDate.now())) throw refuse("The payment date is in the future.", HttpStatus.BAD_REQUEST, "PAYMENT_DATE");
        requireBank(tenant, r.bankAccountId());
        UUID id = UUID.randomUUID();
        boolean toLedger = posts(b, accountingOn);
        jdbc.update("INSERT INTO " + b.payments() + " (id, tenant_id, invoice_id, amount, paid_on, bank_account_id, method, reference, request_key, to_ledger, recorded_by, recorded_by_name) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenant.getValue(), invoiceId, r.amount(), r.paidOn(), r.bankAccountId(), blankToNull(r.method()), blankToNull(r.reference()), r.idempotencyKey().trim(), toLedger, by, byName);
        audit(tenant, b, "INVOICE_PAYMENT_RECORDED", id, invoiceNumber, r.amount(), "");
        if (toLedger) later(() -> post(tenant, b, id, invoiceNumber, r.amount(), r.paidOn(), r.bankAccountId()));
        log.info("[{}] Payment {} of R{} on {} tenant={} toLedger={}", b.module(), id, r.amount(), invoiceNumber, tenant, toLedger);
    }

    /** Posts a payment that is in posting problems, with a bank account when it had none. */
    public void postAgain(TenantId tenant, Biller b, UUID invoiceId, String invoiceNumber, UUID paymentId, UUID bankAccountId) {
        Payment p = find(tenant, b, invoiceId, paymentId);
        if (!"PROBLEM".equals(p.ledger())) throw refuse("This payment has nothing left to post.", HttpStatus.CONFLICT, "PAYMENT_NOT_WAITING");
        UUID bank = p.bankAccountId();
        if (bank == null) {
            if (bankAccountId == null) throw refuse("Choose the bank account that received the money.", HttpStatus.BAD_REQUEST, "BANK_ACCOUNT_REQUIRED");
            requireBank(tenant, bankAccountId);
            jdbc.update("UPDATE " + b.payments() + " SET bank_account_id = ? WHERE tenant_id = ? AND id = ?", bankAccountId, tenant.getValue(), paymentId);
            bank = bankAccountId;
        }
        UUID account = bank;
        later(() -> post(tenant, b, paymentId, invoiceNumber, p.amount(), p.paidOn(), account));
    }

    // ── Taking back ──────────────────────────────────────────────────────────────

    /**
     * Reverses a payment that was recorded by mistake or did not clear. Up to the limit at once; above it the request waits for {@link #approveReversal}.
     *
     * @return the amount to take off the invoice now; empty while it waits
     */
    public Optional<BigDecimal> reverse(TenantId tenant, Biller b, UUID invoiceId, String invoiceNumber, UUID paymentId, String reason, UUID by, String byName) {
        Payment p = find(tenant, b, invoiceId, paymentId);
        if (p.reversed()) throw refuse("This payment was already reversed.", HttpStatus.CONFLICT, "PAYMENT_REVERSED");
        if (p.reversalRequestedBy() != null) throw refuse("This reversal already waits for a second person.", HttpStatus.CONFLICT, "REVERSAL_REQUESTED");
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 10 || why.length() > 500) throw refuse("Give the reason, in 10 to 500 characters.", HttpStatus.BAD_REQUEST, "REVERSAL_REASON");
        jdbc.update("UPDATE " + b.payments() + " SET reversal_reason = ?, reversal_requested_by = ?, reversal_requested_by_name = ?, reversal_requested_at = now() WHERE tenant_id = ? AND id = ?",
                why, by, byName, tenant.getValue(), paymentId);
        if (p.amount().compareTo(secondPersonAbove) > 0) {
            audit(tenant, b, "INVOICE_PAYMENT_REVERSAL_REQUESTED", paymentId, invoiceNumber, p.amount(), why);
            return Optional.empty();
        }
        return Optional.of(takeBack(tenant, b, invoiceNumber, p, why, by, byName));
    }

    /** The second person. Somebody alone in the company may approve their own request; that is written to the audit trail. */
    public BigDecimal approveReversal(TenantId tenant, Biller b, UUID invoiceId, String invoiceNumber, UUID paymentId, UUID by, String byName) {
        Payment p = waiting(tenant, b, invoiceId, paymentId);
        String permission = b.permissions().stream().filter(x -> duties.otherHolders(tenant, x, by) > 0).findFirst().orElse(b.permissions().get(0));
        duties.require(tenant, permission, p.reversalRequestedBy(), by, "You asked for this reversal, so somebody else must approve it.",
                "INVOICE_PAYMENT", paymentId, "approved their own reversal of a payment of R" + p.amount() + " on " + invoiceNumber);
        return takeBack(tenant, b, invoiceNumber, p, p.reversalReason(), by, byName);
    }

    /** The payment stays. The person who asked may also take the request back this way. */
    public void declineReversal(TenantId tenant, Biller b, UUID invoiceId, String invoiceNumber, UUID paymentId) {
        Payment p = waiting(tenant, b, invoiceId, paymentId);
        jdbc.update("UPDATE " + b.payments() + " SET reversal_reason = NULL, reversal_requested_by = NULL, reversal_requested_by_name = NULL, reversal_requested_at = NULL WHERE tenant_id = ? AND id = ?",
                tenant.getValue(), paymentId);
        audit(tenant, b, "INVOICE_PAYMENT_REVERSAL_DECLINED", paymentId, invoiceNumber, p.amount(), p.reversalReason());
    }

    private Payment waiting(TenantId tenant, Biller b, UUID invoiceId, UUID paymentId) {
        Payment p = find(tenant, b, invoiceId, paymentId);
        if (p.reversed() || p.reversalRequestedBy() == null) throw refuse("No reversal is waiting for this payment.", HttpStatus.CONFLICT, "NO_REVERSAL_WAITING");
        return p;
    }

    /** In the caller's own transaction: when the opposite journal is refused (today is in a closed period), the payment is not reversed either and the person sees why. */
    private BigDecimal takeBack(TenantId tenant, Biller b, String invoiceNumber, Payment p, String why, UUID by, String byName) {
        jdbc.update("UPDATE " + b.payments() + " SET reversed_by = ?, reversed_by_name = ?, reversed_at = now() WHERE tenant_id = ? AND id = ?", by, byName, tenant.getValue(), p.id());
        accounting.findPostedEntry(tenant, receivedKey(b, p.id())).filter(AccountingFacade.PostedEntry::isPosted).ifPresentOrElse(
                e -> accounting.reverseOnce(tenant, e.id(), PostingKeys.of(b.module(), "payment-reversed", p.id()), "Payment reversed: " + invoiceNumber + " (" + why + ")", by),
                // It never reached the ledger, so there is nothing to take back, and nobody may post it any more.
                () -> accounting.dismissPostingFailure(tenant, receivedKey(b, p.id()), "The payment was reversed", by));
        audit(tenant, b, "INVOICE_PAYMENT_REVERSED", p.id(), invoiceNumber, p.amount(), why);
        return p.amount();
    }

    // ── Reading ──────────────────────────────────────────────────────────────────

    public Overview overview(TenantId tenant, Biller b, UUID invoiceId, boolean accountingOn) {
        List<Payment> rows = jdbc.query(select(b) + " WHERE p.tenant_id = ? AND p.invoice_id = ? ORDER BY p.paid_on, p.created_at", ROW, b.module(), b.module(), tenant.getValue(), invoiceId);
        List<BankOption> banks = accounting.getBankAccounts(tenant).stream().filter(BankAccountResponse::active).map(a -> new BankOption(a.id(), label(a), a.accountId() != null)).toList();
        return new Overview(posts(b, accountingOn), secondPersonAbove, banks, rows);
    }

    private boolean posts(Biller b, boolean accountingOn) { return accountingOn && posting.contains(b.module()); }

    private Payment find(TenantId tenant, Biller b, UUID invoiceId, UUID paymentId) {
        return jdbc.query(select(b) + " WHERE p.tenant_id = ? AND p.invoice_id = ? AND p.id = ?", ROW, b.module(), b.module(), tenant.getValue(), invoiceId, paymentId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Payment", paymentId.toString()));
    }

    private static String select(Biller b) {
        return "SELECT p.*, CASE WHEN p.reversed_at IS NOT NULL THEN 'REVERSED' WHEN NOT p.to_ledger THEN 'NOT_POSTED' "
                + "WHEN EXISTS (SELECT 1 FROM acc_journal_entries e WHERE e.tenant_id = p.tenant_id AND e.source_key = ? || ':payment-received:' || p.id AND e.deleted_at IS NULL) THEN 'POSTED' "
                + "WHEN EXISTS (SELECT 1 FROM acc_posting_failures f WHERE f.tenant_id = p.tenant_id AND f.source_key = ? || ':payment-received:' || p.id AND f.status = 'DISMISSED') THEN 'BY_HAND' ELSE 'PROBLEM' END AS ledger "
                + "FROM " + b.payments() + " p";
    }

    private static final RowMapper<Payment> ROW = (rs, n) -> new Payment(rs.getObject("id", UUID.class), rs.getObject("invoice_id", UUID.class), rs.getBigDecimal("amount"),
            rs.getObject("paid_on", LocalDate.class), rs.getObject("bank_account_id", UUID.class), rs.getString("method"), rs.getString("reference"), rs.getString("recorded_by_name"),
            at(rs, "created_at"), rs.getString("ledger"), rs.getString("reversal_reason"), rs.getObject("reversal_requested_by", UUID.class), rs.getString("reversal_requested_by_name"),
            at(rs, "reversed_at"), rs.getString("reversed_by_name"));

    private static Instant at(ResultSet rs, String column) throws SQLException {
        var t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    // ── Posting ──────────────────────────────────────────────────────────────────

    private static String receivedKey(Biller b, UUID paymentId) { return PostingKeys.of(b.module(), "payment-received", paymentId); }

    private static void later(Runnable post) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { post.run(); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { post.run(); }
        });
    }

    /** Never throws: the payment stands, whatever happens to its journal. */
    private void post(TenantId tenant, Biller b, UUID paymentId, String invoiceNumber, BigDecimal amount, LocalDate paidOn, UUID bank) {
        String key = receivedKey(b, paymentId), what = "Payment received: " + b.label() + " " + invoiceNumber;
        try {
            // In a transaction of its own that ends here: the first call makes the standard chart of accounts, and the posting that follows must see it.
            Optional<UUID> debtors = apart.execute(s -> accounting.getAccounts(tenant).stream().filter(a -> DEBTORS.equals(a.accountCode())).map(AccountResponse::id).findFirst());
            Optional<UUID> gl = bank == null ? Optional.empty() : apart.execute(s -> accounting.resolveBankAccountGL(tenant, bank));
            String problem = bank == null ? "No bank account was chosen, so the ledger does not know where the money went"
                    : gl.isEmpty() ? "The bank account is closed or not linked to a ledger account"
                    : debtors.isEmpty() ? "The chart of accounts has no active account " + DEBTORS + " (debtors)" : null;
            if (problem != null) {
                accounting.recordPostingFailure(tenant, key, what, problem + ". Put it right, then press \"Post again\" at the payments of " + invoiceNumber);
                return;
            }
            accounting.postOnceOrRecord(tenant, key, new CreateJournalEntryRequest(paidOn, what, invoiceNumber, "PAYMENT",
                    List.of(new JournalLineRequest(gl.get(), what, amount, null), new JournalLineRequest(debtors.get(), what, null, amount))));
        } catch (Exception e) {
            accounting.recordUnexpectedPostingFailure(tenant, key, what, e);
            log.error("[{}] Payment not posted key={} tenant={}: {}", b.module(), key, tenant, e.getMessage(), e);
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private void requireBank(TenantId tenant, UUID id) {
        if (id != null && accounting.getBankAccounts(tenant).stream().noneMatch(a -> a.active() && a.id().equals(id))) throw new ResourceNotFoundException("BankAccount", id.toString());
    }

    private void audit(TenantId tenant, Biller b, String action, UUID paymentId, String invoiceNumber, BigDecimal amount, String reason) {
        trail.record(tenant, action, "INVOICE_PAYMENT", paymentId, Map.of(), Map.of("module", b.module(), "invoice", invoiceNumber, "amount", amount.toPlainString(), "reason", reason));
    }

    private static String label(BankAccountResponse a) {
        String n = a.accountNumber() == null ? "" : a.accountNumber().trim();
        return a.bankName() + ", " + a.accountName() + (n.isEmpty() ? "" : " (…" + n.substring(Math.max(0, n.length() - 4)) + ")");
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static HandyFlowException refuse(String message, HttpStatus status, String code) { return new HandyFlowException(message, status, code); }
}
