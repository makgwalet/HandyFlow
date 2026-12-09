package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A bank reconciliation as a signed record: statement balances, what the lines add up to, what the books say, who signed. */
@Service
@RequiredArgsConstructor
public class BkReconciliationService {

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final BkClientAccessService access;
    private final BkSettingsService settings;

    public record Figures(int year, int month, BigDecimal statementOpening, BigDecimal statementClosing, BigDecimal linesIn,
                          BigDecimal linesOut, BigDecimal statementDifference, BigDecimal bookBalance, BigDecimal bookDifference,
                          long unreconciled, BigDecimal suggestedOpening, String problem) {}

    public record Record(UUID id, UUID bankAccountId, int year, int month, BigDecimal statementOpening, BigDecimal statementClosing,
                         BigDecimal statementDifference, BigDecimal bookBalance, BigDecimal bookDifference, int unreconciled,
                         String note, UUID signedBy, Instant signedAt, boolean current,
                         UUID reviewedBy, Instant reviewedAt, String reviewNote) {}

    public record ReviewRequest(String note) {}

    public record SignRequest(Integer year, Integer month, BigDecimal statementOpening, BigDecimal statementClosing, String note) {}

    private UUID ledgerAccountOf(TenantId tenantId, UUID clientId, UUID bankAccountId) {
        access.require(tenantId, clientId);
        List<UUID> r = jdbc.query("SELECT account_id FROM bk_bank_accounts WHERE id = ? AND client_id = ? AND tenant_id = ? AND deleted_at IS NULL",
                (rs, n) -> rs.getObject("account_id", UUID.class), bankAccountId, clientId, tenantId.getValue());
        if (r.isEmpty()) throw new HandyFlowException("Bank account not found for this client", HttpStatus.NOT_FOUND, "BANK_ACCOUNT_NOT_FOUND");
        return r.get(0);
    }

    private BigDecimal sum(String sql, Object... args) {
        BigDecimal v = jdbc.queryForObject(sql, BigDecimal.class, args);
        return v == null ? BigDecimal.ZERO : v;
    }

    @Transactional(readOnly = true)
    public Figures figures(TenantId tenantId, UUID clientId, UUID bankAccountId, int year, int month, BigDecimal opening, BigDecimal closing) {
        UUID ledger = ledgerAccountOf(tenantId, clientId, bankAccountId);
        String bad = BkReconRules.problemWithMonth(year, month);
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "INVALID_MONTH");
        LocalDate from = LocalDate.of(year, month, 1), to = from.plusMonths(1).minusDays(1);
        BigDecimal in = sum("SELECT SUM(amount) FROM bk_bank_transactions WHERE tenant_id = ? AND bank_account_id = ? AND transaction_type = 'CREDIT' AND transaction_date BETWEEN ? AND ?",
                tenantId.getValue(), bankAccountId, Date.valueOf(from), Date.valueOf(to));
        BigDecimal out = sum("SELECT SUM(amount) FROM bk_bank_transactions WHERE tenant_id = ? AND bank_account_id = ? AND transaction_type = 'DEBIT' AND transaction_date BETWEEN ? AND ?",
                tenantId.getValue(), bankAccountId, Date.valueOf(from), Date.valueOf(to));
        Long open = jdbc.queryForObject("SELECT COUNT(*) FROM bk_bank_transactions WHERE tenant_id = ? AND bank_account_id = ? AND reconciled = false AND transaction_date BETWEEN ? AND ?",
                Long.class, tenantId.getValue(), bankAccountId, Date.valueOf(from), Date.valueOf(to));
        BigDecimal book = ledger == null ? null : sum("""
                SELECT SUM(l.debit_amount - l.credit_amount) FROM bk_journal_lines l JOIN bk_journal_entries e ON e.id = l.journal_entry_id
                 WHERE e.tenant_id = ? AND e.client_id = ? AND e.status = 'POSTED' AND e.deleted_at IS NULL AND l.account_id = ? AND e.entry_date <= ?""",
                tenantId.getValue(), clientId, ledger, Date.valueOf(to));
        List<BigDecimal> prev = jdbc.query("""
                SELECT statement_closing FROM bk_reconciliations WHERE bank_account_id = ? AND superseded_at IS NULL
                   AND (period_year * 12 + period_month) < ? ORDER BY period_year DESC, period_month DESC LIMIT 1""",
                (rs, n) -> rs.getBigDecimal(1), bankAccountId, year * 12 + month);
        BigDecimal diff = opening == null || closing == null ? null : BkReconRules.statementDifference(opening, closing, in, out);
        BigDecimal bookDiff = closing == null ? null : BkReconRules.bookDifference(book, closing);
        return new Figures(year, month, opening, closing, in, out, diff, book, bookDiff, open == null ? 0 : open,
                prev.isEmpty() ? null : prev.get(0), null);
    }

    @Transactional
    public Record signOff(TenantId tenantId, UUID clientId, UUID bankAccountId, UUID by, SignRequest req) {
        if (req == null || req.year() == null || req.month() == null || req.statementOpening() == null || req.statementClosing() == null) {
            throw new HandyFlowException("Enter the month and the statement's opening and closing balances", HttpStatus.BAD_REQUEST, "RECONCILIATION_INCOMPLETE");
        }
        Figures f = figures(tenantId, clientId, bankAccountId, req.year(), req.month(), req.statementOpening(), req.statementClosing());
        String note = req.note() == null ? null : req.note().trim();
        String problem = BkReconRules.signProblem(f.statementDifference(), f.bookDifference(), f.unreconciled(), note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "RECONCILIATION_NEEDS_NOTE");
        jdbc.update("UPDATE bk_reconciliations SET superseded_at = now() WHERE bank_account_id = ? AND period_year = ? AND period_month = ? AND superseded_at IS NULL",
                bankAccountId, req.year(), req.month());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO bk_reconciliations (id, tenant_id, client_id, bank_account_id, period_year, period_month, statement_opening, statement_closing,
                    lines_in, lines_out, statement_difference, book_balance, book_difference, unreconciled_count, note, signed_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, tenantId.getValue(), clientId, bankAccountId, req.year(), req.month(), f.statementOpening(), f.statementClosing(), f.linesIn(), f.linesOut(),
                f.statementDifference(), f.bookBalance(), f.bookDifference(), (int) f.unreconciled(), note, by);
        trail.record(tenantId, "BK_RECONCILIATION_SIGNED_OFF", "BK_RECONCILIATION", id, Map.of(),
                Map.of("bankAccountId", String.valueOf(bankAccountId), "period", req.year() + "-" + req.month(),
                        "statementDifference", String.valueOf(f.statementDifference()), "unreconciled", f.unreconciled(),
                        "note", note == null ? "" : note, "signedBy", String.valueOf(by)));
        return list(tenantId, clientId, bankAccountId).stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<Record> list(TenantId tenantId, UUID clientId, UUID bankAccountId) {
        ledgerAccountOf(tenantId, clientId, bankAccountId);
        return jdbc.query("""
                SELECT * FROM bk_reconciliations WHERE tenant_id = ? AND client_id = ? AND bank_account_id = ?
                 ORDER BY period_year DESC, period_month DESC, signed_at DESC""",
                (rs, n) -> new Record(rs.getObject("id", UUID.class), rs.getObject("bank_account_id", UUID.class), rs.getInt("period_year"),
                        rs.getInt("period_month"), rs.getBigDecimal("statement_opening"), rs.getBigDecimal("statement_closing"),
                        rs.getBigDecimal("statement_difference"), rs.getBigDecimal("book_balance"), rs.getBigDecimal("book_difference"),
                        rs.getInt("unreconciled_count"), rs.getString("note"), rs.getObject("signed_by", UUID.class),
                        rs.getTimestamp("signed_at").toInstant(), rs.getTimestamp("superseded_at") == null,
                        rs.getObject("reviewed_by", UUID.class), rs.getTimestamp("reviewed_at") == null ? null : rs.getTimestamp("reviewed_at").toInstant(),
                        rs.getString("review_note")),
                tenantId.getValue(), clientId, bankAccountId);
    }

    /** A second person confirms a signed reconciliation. Only the current record, only once; reviewing your own sign-off needs a reason when separation is on. */
    @Transactional
    public Record review(TenantId tenantId, UUID clientId, UUID bankAccountId, UUID reconId, UUID by, ReviewRequest req) {
        ledgerAccountOf(tenantId, clientId, bankAccountId); // also checks the account belongs to the client and that the person may see the client
        List<Object[]> rows = jdbc.query("SELECT signed_by, superseded_at, reviewed_at FROM bk_reconciliations WHERE id = ? AND tenant_id = ? AND client_id = ? AND bank_account_id = ?",
                (rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getTimestamp(2), rs.getTimestamp(3)}, reconId, tenantId.getValue(), clientId, bankAccountId);
        if (rows.isEmpty()) throw new HandyFlowException("Reconciliation not found", HttpStatus.NOT_FOUND, "RECONCILIATION_NOT_FOUND");
        Object[] r = rows.get(0);
        boolean self = by != null && by.equals(r[0]);
        String note = req == null || req.note() == null || req.note().isBlank() ? null : req.note().trim();
        String problem = BkReconReviewRules.problem(r[1] != null, r[2] != null, settings.reconciliationReviewOn(tenantId), self, note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "RECONCILIATION_REVIEW_REFUSED");
        int done = jdbc.update("UPDATE bk_reconciliations SET reviewed_by = ?, reviewed_at = now(), review_note = ? WHERE id = ? AND tenant_id = ? AND reviewed_at IS NULL AND superseded_at IS NULL",
                by, note, reconId, tenantId.getValue());
        if (done == 0) throw new HandyFlowException("This reconciliation has just been reviewed or replaced. Reload and try again.", HttpStatus.CONFLICT, "RECONCILIATION_REVIEW_REFUSED");
        trail.record(tenantId, "BK_RECONCILIATION_REVIEWED", "BK_RECONCILIATION", reconId, Map.of(),
                Map.of("reviewedBy", String.valueOf(by), "signedBy", String.valueOf(r[0]), "samePerson", self, "note", note == null ? "" : note));
        return list(tenantId, clientId, bankAccountId).stream().filter(x -> x.id().equals(reconId)).findFirst().orElseThrow();
    }
}
