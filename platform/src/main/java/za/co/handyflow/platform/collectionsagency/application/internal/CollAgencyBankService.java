package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyBankMatchRules.Candidate;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyBankMatchRules.Match;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Trust bank statement lines, kept to check that recorded receipts really arrived. This is evidence for matching, not a ledger:
 * nothing here posts anywhere or changes a balance.
 */
@Service
@RequiredArgsConstructor
public class CollAgencyBankService {

    static final int TOLERANCE_DAYS = 3;
    private final JdbcTemplate jdbc;

    public record NewLine(LocalDate date, String description, String reference, BigDecimal amount) {}
    public record ImportResult(UUID importId, int imported, int skippedDuplicates, int autoMatched, int unmatchedCredits) {}
    public record ReceiptView(UUID id, UUID clientId, String clientName, UUID debtorAccountId, String accountReference, LocalDate date, BigDecimal amount, String reference) {}
    public record LineView(UUID id, LocalDate date, String description, String reference, BigDecimal amount, String status,
                           String matchKind, String ignoreReason, ReceiptView matched, String suggestionKind, ReceiptView suggestion, String reason) {}
    public record Summary(CollAgencyBankMatchRules.Summary balances, BigDecimal unmatchedCredits, BigDecimal receiptsWithoutBankLine, int unmatchedCreditCount, int receiptsWithoutBankLineCount) {}

    private static final String RECEIPT_SELECT =
            "SELECT t.id, t.client_id, c.trading_name, t.debtor_account_id, a.account_reference, t.transaction_date, t.amount, t.reference "
                    + "FROM collagency_trust_transactions t JOIN collagency_clients c ON c.id = t.client_id LEFT JOIN collagency_debtor_accounts a ON a.id = t.debtor_account_id ";
    private static final String OPEN_RECEIPT =
            "t.tenant_id = ? AND t.transaction_type = 'RECEIPT' "
                    + "AND NOT EXISTS (SELECT 1 FROM collagency_trust_transactions r WHERE r.reverses_transaction_id = t.id) "
                    + "AND NOT EXISTS (SELECT 1 FROM collagency_bank_lines b WHERE b.tenant_id = t.tenant_id AND b.matched_transaction_id = t.id) ";

    private ReceiptView receipt(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ReceiptView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5),
                rs.getDate(6).toLocalDate(), rs.getBigDecimal(7), rs.getString(8));
    }

    /** Receipts not reversed and not yet matched to a statement line. */
    @Transactional(readOnly = true)
    public List<ReceiptView> openReceipts(TenantId tenantId) {
        return jdbc.query(RECEIPT_SELECT + "WHERE " + OPEN_RECEIPT + "ORDER BY t.transaction_date", (rs, i) -> receipt(rs), tenantId.getValue());
    }

    private static List<Candidate> candidates(List<ReceiptView> receipts) {
        return receipts.stream().map(r -> new Candidate(r.id().toString(), r.date(), r.amount(), r.reference())).toList();
    }

    @Transactional
    public ImportResult importLines(TenantId tenantId, String fileName, List<NewLine> lines, UUID userId) {
        if (lines == null || lines.isEmpty()) throw new HandyFlowException("The file has no lines.", HttpStatus.BAD_REQUEST, "EMPTY_IMPORT");
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            if (l.date() == null || l.amount() == null) throw new HandyFlowException("Row " + (i + 1) + " needs a date and an amount.", HttpStatus.BAD_REQUEST, "INVALID_IMPORT_LINE");
        }
        List<CollAgencyBankMatchRules.Line> rules = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) rules.add(new CollAgencyBankMatchRules.Line(String.valueOf(i), lines.get(i).date(), lines.get(i).description(), lines.get(i).reference(), lines.get(i).amount()));
        List<String> prints = CollAgencyBankMatchRules.fingerprints(rules);
        UUID importId = UUID.randomUUID();
        jdbc.update("INSERT INTO collagency_bank_imports (id, tenant_id, file_name, line_count, imported_by) VALUES (?, ?, ?, 0, ?)", importId, tenantId.getValue(), fileName, userId);
        List<ReceiptView> open = new ArrayList<>(openReceipts(tenantId));
        int imported = 0, skipped = 0, auto = 0, unmatchedCredits = 0;
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            UUID id = UUID.randomUUID();
            int inserted = jdbc.update("INSERT INTO collagency_bank_lines (id, tenant_id, import_id, line_hash, line_date, description, reference, amount) VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (tenant_id, line_hash) DO NOTHING",
                    id, tenantId.getValue(), importId, prints.get(i), java.sql.Date.valueOf(l.date()), l.description(), l.reference(), l.amount());
            if (inserted == 0) { skipped++; continue; }
            imported++;
            Match m = CollAgencyBankMatchRules.match(rules.get(i), candidates(open), TOLERANCE_DAYS);
            if ("EXACT".equals(m.kind())) {
                jdbc.update("UPDATE collagency_bank_lines SET status = 'MATCHED', matched_transaction_id = ?, match_kind = 'AUTO', decided_at = now() WHERE id = ? AND tenant_id = ?",
                        UUID.fromString(m.candidateId()), id, tenantId.getValue());
                open.removeIf(r -> r.id().toString().equals(m.candidateId()));
                auto++;
            } else if (l.amount().signum() > 0) unmatchedCredits++;
        }
        jdbc.update("UPDATE collagency_bank_imports SET line_count = ?, skipped_count = ? WHERE id = ? AND tenant_id = ?", imported, skipped, importId, tenantId.getValue());
        return new ImportResult(importId, imported, skipped, auto, unmatchedCredits);
    }

    /** Statement lines with the status asked for (or all), newest first. Unmatched credits carry the system's suggestion, if any. */
    @Transactional(readOnly = true)
    public List<LineView> lines(TenantId tenantId, String status) {
        List<Object[]> raw = jdbc.query("SELECT id, line_date, description, reference, amount, status, match_kind, ignore_reason, matched_transaction_id FROM collagency_bank_lines "
                        + "WHERE tenant_id = ? AND (?::text IS NULL OR status = ?) ORDER BY line_date DESC, created_at DESC LIMIT 1000",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6),
                        rs.getString(7), rs.getString(8), rs.getObject(9, UUID.class)}, tenantId.getValue(), status, status);
        List<ReceiptView> open = openReceipts(tenantId);
        List<LineView> out = new ArrayList<>();
        for (Object[] r : raw) {
            UUID id = (UUID) r[0];
            ReceiptView matched = r[8] == null ? null : receiptById(tenantId, (UUID) r[8]);
            ReceiptView suggestion = null;
            String kind = null, reason = null;
            if ("UNMATCHED".equals(r[5])) {
                Match m = CollAgencyBankMatchRules.match(new CollAgencyBankMatchRules.Line(id.toString(), (LocalDate) r[1], (String) r[2], (String) r[3], (BigDecimal) r[4]),
                        candidates(open), TOLERANCE_DAYS);
                kind = m.kind();
                reason = m.reason();
                if (m.candidateId() != null) suggestion = open.stream().filter(o -> o.id().toString().equals(m.candidateId())).findFirst().orElse(null);
            }
            out.add(new LineView(id, (LocalDate) r[1], (String) r[2], (String) r[3], (BigDecimal) r[4], (String) r[5], (String) r[6], (String) r[7], matched, kind, suggestion, reason));
        }
        return out;
    }

    private ReceiptView receiptById(TenantId tenantId, UUID id) {
        List<ReceiptView> rows = jdbc.query(RECEIPT_SELECT + "WHERE t.tenant_id = ? AND t.id = ?", (rs, i) -> receipt(rs), tenantId.getValue(), id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Transactional
    public void match(TenantId tenantId, UUID lineId, UUID transactionId, UUID userId) {
        List<Object[]> line = jdbc.query("SELECT amount, status FROM collagency_bank_lines WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new Object[]{rs.getBigDecimal(1), rs.getString(2)}, lineId, tenantId.getValue());
        if (line.isEmpty()) throw new ResourceNotFoundException("CollAgencyBankLine", lineId.toString());
        List<Object[]> txn = jdbc.query("SELECT amount, transaction_type FROM collagency_trust_transactions WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new Object[]{rs.getBigDecimal(1), rs.getString(2)}, transactionId, tenantId.getValue());
        if (txn.isEmpty()) throw new ResourceNotFoundException("CollAgencyTrustTransaction", transactionId.toString());
        boolean reversed = count("SELECT count(*) FROM collagency_trust_transactions WHERE tenant_id = ? AND reverses_transaction_id = ?", tenantId, transactionId) > 0;
        boolean taken = count("SELECT count(*) FROM collagency_bank_lines WHERE tenant_id = ? AND matched_transaction_id = ?", tenantId, transactionId) > 0;
        String problem = CollAgencyBankMatchRules.manualProblem((BigDecimal) line.get(0)[0], (BigDecimal) txn.get(0)[0], (String) line.get(0)[1], taken, reversed, "RECEIPT".equals(txn.get(0)[1]));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "CANNOT_MATCH");
        jdbc.update("UPDATE collagency_bank_lines SET status = 'MATCHED', matched_transaction_id = ?, match_kind = 'MANUAL', decided_by = ?, decided_at = now() WHERE id = ? AND tenant_id = ?",
                transactionId, userId, lineId, tenantId.getValue());
    }

    @Transactional
    public void unmatch(TenantId tenantId, UUID lineId, UUID userId) {
        int n = jdbc.update("UPDATE collagency_bank_lines SET status = 'UNMATCHED', matched_transaction_id = NULL, match_kind = NULL, ignore_reason = NULL, decided_by = ?, decided_at = now() "
                + "WHERE id = ? AND tenant_id = ? AND status IN ('MATCHED', 'IGNORED')", userId, lineId, tenantId.getValue());
        if (n == 0) throw new HandyFlowException("This statement line is not matched or ignored.", HttpStatus.CONFLICT, "NOTHING_TO_UNDO");
    }

    @Transactional
    public void ignore(TenantId tenantId, UUID lineId, String reason, UUID userId) {
        if (reason == null || reason.isBlank()) throw new HandyFlowException("Write down why this line is not a debtor payment.", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        int n = jdbc.update("UPDATE collagency_bank_lines SET status = 'IGNORED', ignore_reason = ?, decided_by = ?, decided_at = now() WHERE id = ? AND tenant_id = ? AND status = 'UNMATCHED'",
                reason.trim(), userId, lineId, tenantId.getValue());
        if (n == 0) throw new HandyFlowException("Only an unmatched line can be ignored.", HttpStatus.CONFLICT, "CANNOT_IGNORE");
    }

    private int count(String sql, TenantId tenantId, UUID id) {
        Integer n = jdbc.queryForObject(sql, Integer.class, tenantId.getValue(), id);
        return n == null ? 0 : n;
    }

    /** Receipts recorded at least this many days ago with no statement line behind them. */
    @Transactional(readOnly = true)
    public List<ReceiptView> unverifiedReceipts(TenantId tenantId, int olderThanDays) {
        LocalDate cutoff = LocalDate.now().minusDays(Math.max(0, olderThanDays));
        return openReceipts(tenantId).stream().filter(r -> !r.date().isAfter(cutoff)).toList();
    }

    /** What the ledger says is held for all clients against the bank balance given, with the two things that usually explain a difference. */
    @Transactional(readOnly = true)
    public Summary summary(TenantId tenantId, BigDecimal bankBalance) {
        BigDecimal held = jdbc.queryForObject("SELECT COALESCE(SUM(trust_balance), 0) FROM collagency_clients WHERE tenant_id = ? AND deleted_at IS NULL", BigDecimal.class, tenantId.getValue());
        BigDecimal credits = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM collagency_bank_lines WHERE tenant_id = ? AND status = 'UNMATCHED' AND amount > 0", BigDecimal.class, tenantId.getValue());
        Integer creditCount = jdbc.queryForObject("SELECT count(*) FROM collagency_bank_lines WHERE tenant_id = ? AND status = 'UNMATCHED' AND amount > 0", Integer.class, tenantId.getValue());
        List<ReceiptView> open = openReceipts(tenantId);
        BigDecimal unverified = open.stream().map(ReceiptView::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Summary(CollAgencyBankMatchRules.summary(held, bankBalance), credits, unverified, creditCount == null ? 0 : creditCount, open.size());
    }
}
