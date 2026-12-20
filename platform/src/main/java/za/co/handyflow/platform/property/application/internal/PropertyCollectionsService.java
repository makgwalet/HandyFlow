package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.BankStatement;
import za.co.handyflow.platform.property.domain.model.DebitOrderFile;
import za.co.handyflow.platform.property.domain.model.RentEngine;
import za.co.handyflow.platform.shared.*;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/** Money coming in without a payments provider (PR-9): bank statement import, the debit order register and its collection file, and screening records. */
@Service
@RequiredArgsConstructor
public class PropertyCollectionsService {

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final PropertyPrivacyService privacy;
    private final FieldEncryptionService encryption;
    private final PropertyScopeService scope;

    public record ImportResult(UUID importId, int lines, int duplicates, int matched, List<String> problems) {}
    public record BankLine(UUID id, UUID importId, int lineNo, LocalDate date, String description, String reference, BigDecimal amount,
                           String status, UUID leaseId, String lessee, String unit, String confidence) {}
    public record DebitOrder(UUID id, UUID leaseId, String lessee, String unit, String holder, String bank, String branch, String accountMasked,
                             String accountType, int collectionDay, LocalDate mandateSignedOn, String status) {}
    public record DebitOrderRequest(UUID leaseId, String holder, String bank, String branch, String account, String accountType, int collectionDay, LocalDate mandateSignedOn) {}
    public record Screening(UUID id, UUID leaseId, String applicant, String provider, Integer score, String reportRef, String notes, String status, LocalDate createdOn, LocalDate decidedOn) {}

    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }

    // ── bank import ───────────────────────────────────────────────────────────

    @Transactional
    public ImportResult importCsv(TenantId t, UUID bankAccountId, String filename, String csv, UUID user) {
        if (csv != null && csv.length() > 3_000_000) throw bad("The file is too big. Split it by month.", "TOO_BIG");
        BankStatement.Parsed p = BankStatement.parse(csv);
        if (p.lines().isEmpty()) throw bad(p.problems().isEmpty() ? "No transactions found." : p.problems().get(0), "NO_LINES");
        List<BankStatement.Candidate> cands = candidates(t);
        UUID imp = UUID.randomUUID();
        jdbc.update("INSERT INTO property_bank_imports (id, tenant_id, bank_account_id, filename, created_by, lines_total) VALUES (?,?,?,?,?,?)",
                imp, t.getValue(), bankAccountId, filename == null ? null : (filename.length() > 200 ? filename.substring(0, 200) : filename), user, p.lines().size());
        Map<String, Integer> seen = new HashMap<>();
        int dup = 0, matched = 0;
        for (BankStatement.Line l : p.lines()) {
            String base = BankStatement.dedupeKey(l, 0);
            int nth = seen.merge(base, 1, Integer::sum) - 1;
            BankStatement.Match m = BankStatement.match(l, cands);
            int n = jdbc.update("""
                    INSERT INTO property_bank_lines (id, import_id, tenant_id, line_no, tx_date, description, reference, amount, dedupe_key, status, lease_id, confidence)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT (tenant_id, dedupe_key) DO NOTHING""",
                    UUID.randomUUID(), imp, t.getValue(), l.lineNo(), Date.valueOf(l.date()), l.description(), l.reference(), l.amount(),
                    BankStatement.dedupeKey(l, nth), m == null ? "NEW" : "MATCHED", m == null ? null : m.leaseId(), m == null ? null : m.confidence());
            if (n == 0) dup++; else if (m != null) matched++;
        }
        jdbc.update("UPDATE property_bank_imports SET lines_duplicate = ? WHERE id = ?", dup, imp);
        return new ImportResult(imp, p.lines().size(), dup, matched, p.problems());
    }

    private List<BankStatement.Candidate> candidates(TenantId t) {
        List<Object[]> rows = jdbc.query("""
                SELECT l.id, l.lessee_name, u.unit_number, l.monthly_rent FROM leases l LEFT JOIN property_units u ON u.id = l.unit_id
                 WHERE l.tenant_id = ? AND l.status = 'ACTIVE' AND l.deleted_at IS NULL""",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)}, t.getValue());
        List<BankStatement.Candidate> out = new ArrayList<>();
        for (Object[] r : rows) {
            BigDecimal owing = ledger.openCharges(t, (UUID) r[0]).stream().map(RentEngine.Open::owing).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.add(new BankStatement.Candidate((UUID) r[0], (String) r[1], (String) r[2], (BigDecimal) r[3], owing));
        }
        return out;
    }

    public List<BankLine> lines(TenantId t, String status) {
        PropertyScopeService.Limit lim = scope.byLease(t, "b.lease_id");
        java.util.List<Object> args = new java.util.ArrayList<>(java.util.List.of(t.getValue()));
        args.add(status); args.add(status); args.addAll(lim.args());
        return jdbc.query("""
                SELECT b.id, b.import_id, b.line_no, b.tx_date, b.description, b.reference, b.amount, b.status, b.lease_id, l.lessee_name, u.unit_number, b.confidence
                  FROM property_bank_lines b LEFT JOIN leases l ON l.id = b.lease_id LEFT JOIN property_units u ON u.id = l.unit_id
                 WHERE b.tenant_id = ? AND (?::text IS NULL OR b.status = ?)""" + lim.sql() + """
 ORDER BY b.tx_date DESC, b.line_no LIMIT 500""",
                (rs, i) -> new BankLine(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getDate(4).toLocalDate(), rs.getString(5), rs.getString(6),
                        rs.getBigDecimal(7), rs.getString(8), rs.getObject(9, UUID.class), rs.getString(10), rs.getString(11), rs.getString(12)),
                args.toArray());
    }

    @Transactional
    public void assign(TenantId t, UUID lineId, UUID leaseId) {
        Integer ok = jdbc.queryForObject("SELECT count(*) FROM leases WHERE id = ? AND tenant_id = ?", Integer.class, leaseId, t.getValue());
        if (ok == null || ok == 0) throw new ResourceNotFoundException("Lease", leaseId.toString());
        int n = jdbc.update("UPDATE property_bank_lines SET lease_id = ?, status = 'MATCHED', confidence = 'MANUAL' WHERE id = ? AND tenant_id = ? AND status IN ('NEW','MATCHED') AND amount > 0",
                leaseId, lineId, t.getValue());
        if (n == 0) throw new HandyFlowException("This line cannot be matched (it is posted, ignored, or money out)", HttpStatus.CONFLICT, "LINE_STATE");
    }

    @Transactional
    public void ignore(TenantId t, UUID lineId) {
        int n = jdbc.update("UPDATE property_bank_lines SET status = 'IGNORED', lease_id = NULL, confidence = NULL WHERE id = ? AND tenant_id = ? AND status IN ('NEW','MATCHED')", lineId, t.getValue());
        if (n == 0) throw new HandyFlowException("This line is already posted or does not exist", HttpStatus.CONFLICT, "LINE_STATE");
    }

    /** Turns one matched line into a receipt on the lease. The line is claimed first so it can never be posted twice. */
    @Transactional
    public UUID post(TenantId t, UUID lineId, UUID user) {
        List<Object[]> r = jdbc.query("""
                SELECT b.lease_id, b.amount, b.tx_date, b.reference, b.description, i.bank_account_id FROM property_bank_lines b JOIN property_bank_imports i ON i.id = b.import_id
                 WHERE b.id = ? AND b.tenant_id = ? AND b.status = 'MATCHED' AND b.lease_id IS NOT NULL FOR UPDATE OF b""",
                (rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getBigDecimal(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class)}, lineId, t.getValue());
        if (r.isEmpty()) throw new HandyFlowException("This line is not matched to a lease, or is already posted", HttpStatus.CONFLICT, "LINE_STATE");
        Object[] x = r.get(0);
        LocalDate paid = ((LocalDate) x[2]).isAfter(LocalDate.now()) ? LocalDate.now() : (LocalDate) x[2];
        String ref = x[3] != null && !((String) x[3]).isBlank() ? (String) x[3] : (x[4] == null ? null : (String) x[4]);
        if (ref != null && ref.length() > 100) ref = ref.substring(0, 100);
        UUID receipt = ledger.receive(t, (UUID) x[0], (BigDecimal) x[1], paid, "BANK", ref, (UUID) x[5], null, user).receiptId();
        jdbc.update("UPDATE property_bank_lines SET status = 'POSTED', receipt_id = ?, posted_at = NOW(), posted_by = ? WHERE id = ?", receipt, user, lineId);
        return receipt;
    }

    public record PostAll(int posted, int failed) {}

    /** Posts every matched line (only HIGH confidence when {@code highOnly}). One bad line does not stop the rest. */
    public PostAll postAll(TenantId t, boolean highOnly, UUID user) {
        int ok = 0, bad = 0;
        for (BankLine l : lines(t, "MATCHED")) {
            if (highOnly && !"HIGH".equals(l.confidence())) continue;
            try { post(t, l.id(), user); ok++; } catch (RuntimeException e) { bad++; }
        }
        return new PostAll(ok, bad);
    }

    // ── debit orders ──────────────────────────────────────────────────────────

    @Transactional
    public UUID addDebitOrder(TenantId t, DebitOrderRequest r, UUID user) {
        if (r.holder() == null || r.holder().isBlank()) throw bad("The account holder's name is needed.", "HOLDER");
        if (r.branch() == null || !r.branch().trim().matches("\\d{6}")) throw bad("The branch code is six digits.", "BRANCH");
        if (r.account() == null || !r.account().trim().matches("\\d{6,16}")) throw bad("The account number is 6 to 16 digits.", "ACCOUNT");
        if (r.collectionDay() < 1 || r.collectionDay() > 31) throw bad("The collection day is 1 to 31.", "DAY");
        if (r.mandateSignedOn() == null || r.mandateSignedOn().isAfter(LocalDate.now())) throw bad("Give the date the tenant signed the debit order mandate.", "MANDATE");
        String type = r.accountType() == null ? "CURRENT" : r.accountType().trim().toUpperCase();
        if (!Set.of("CURRENT", "SAVINGS", "TRANSMISSION").contains(type)) throw bad("Account type is CURRENT, SAVINGS or TRANSMISSION.", "TYPE");
        Integer l = jdbc.queryForObject("SELECT count(*) FROM leases WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'", Integer.class, r.leaseId(), t.getValue());
        if (l == null || l == 0) throw new ResourceNotFoundException("Active lease", String.valueOf(r.leaseId()));
        Integer open = jdbc.queryForObject("SELECT count(*) FROM property_debit_orders WHERE lease_id = ? AND status IN ('ACTIVE','SUSPENDED')", Integer.class, r.leaseId());
        if (open != null && open > 0) throw new HandyFlowException("This lease already has a debit order. Cancel it first.", HttpStatus.CONFLICT, "EXISTS");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO property_debit_orders (id, tenant_id, lease_id, holder_name, bank_name, branch_code, account_number, account_type, collection_day, mandate_signed_on, created_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)""", id, t.getValue(), r.leaseId(), r.holder().trim(), r.bank() == null ? null : r.bank().trim(), r.branch().trim(),
                EncryptedValue.wrap(encryption.encrypt(r.account().trim())), type, r.collectionDay(), Date.valueOf(r.mandateSignedOn()), user);
        return id;
    }

    public List<DebitOrder> debitOrders(TenantId t) {
        PropertyScopeService.Limit lim = scope.byLease(t, "d.lease_id");
        java.util.List<Object> args = new java.util.ArrayList<>(java.util.List.of(t.getValue()));
        args.addAll(lim.args());
        return jdbc.query("""
                SELECT d.id, d.lease_id, l.lessee_name, u.unit_number, d.holder_name, d.bank_name, d.branch_code, d.account_number, d.account_type, d.collection_day, d.mandate_signed_on, d.status
                  FROM property_debit_orders d JOIN leases l ON l.id = d.lease_id LEFT JOIN property_units u ON u.id = l.unit_id
                 WHERE d.tenant_id = ?""" + lim.sql() + """
 ORDER BY d.status, l.lessee_name""",
                (rs, i) -> new DebitOrder(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getString(7), "****" + last4(rs.getString(8)), rs.getString(9), rs.getInt(10), rs.getDate(11).toLocalDate(), rs.getString(12)), args.toArray());
    }

    private String last4(String stored) {
        String a = EncryptedValue.isEncrypted(stored) ? encryption.decrypt(EncryptedValue.unwrap(stored)) : stored;
        return a.length() <= 4 ? a : a.substring(a.length() - 4);
    }

    @Transactional
    public void setDebitStatus(TenantId t, UUID id, String status) {
        String s = status == null ? "" : status.trim().toUpperCase();
        if (!Set.of("ACTIVE", "SUSPENDED", "CANCELLED").contains(s)) throw bad("Status is ACTIVE, SUSPENDED or CANCELLED.", "STATUS");
        int n = jdbc.update("UPDATE property_debit_orders SET status = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ? AND status <> 'CANCELLED'", s, id, t.getValue());
        if (n == 0) throw new HandyFlowException("Not found, or already cancelled", HttpStatus.CONFLICT, "STATE");
    }

    /** The collection file for one action date: every active order whose collection day falls on it, for what is due and unpaid by then. */
    @Transactional
    public String batch(TenantId t, LocalDate actionDate, UUID user) {
        if (actionDate == null) actionDate = LocalDate.now();
        List<Object[]> orders = jdbc.query("""
                SELECT d.lease_id, d.holder_name, d.branch_code, d.account_number, d.account_type, d.collection_day, l.lessee_name, u.unit_number
                  FROM property_debit_orders d JOIN leases l ON l.id = d.lease_id LEFT JOIN property_units u ON u.id = l.unit_id
                 WHERE d.tenant_id = ? AND d.status = 'ACTIVE' AND l.status = 'ACTIVE'""",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getString(7), rs.getString(8)}, t.getValue());
        List<DebitOrderFile.Row> rows = new ArrayList<>();
        for (Object[] o : orders) {
            if (!DebitOrderFile.collectsOn((Integer) o[5], actionDate)) continue;
            final LocalDate when = actionDate;
            BigDecimal due = ledger.openCharges(t, (UUID) o[0]).stream().filter(c -> !c.due().isAfter(when)).map(RentEngine.Open::owing).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (due.signum() <= 0) continue;
            String acct = (String) o[3];
            acct = EncryptedValue.isEncrypted(acct) ? encryption.decrypt(EncryptedValue.unwrap(acct)) : acct;
            rows.add(new DebitOrderFile.Row((String) o[1], (String) o[2], acct, (String) o[4], due, "RENT " + (o[7] == null ? "" : o[7])));
        }
        privacy.log(t, "DEBIT_ORDER_FILE", null, user, rows.size() + " collection(s) for " + actionDate);
        return DebitOrderFile.csv(rows, actionDate);
    }

    // ── screening ─────────────────────────────────────────────────────────────

    @Transactional
    public UUID addScreening(TenantId t, UUID leaseId, String applicant, String provider, UUID user) {
        if (applicant == null || applicant.isBlank()) throw bad("The applicant's name is needed.", "NAME");
        if (leaseId != null && !privacy.hasConsent(t, leaseId, "CREDIT_CHECK"))
            throw new HandyFlowException("Record the tenant's consent for a credit check first (POPIA).", HttpStatus.CONFLICT, "NO_CONSENT");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO property_screenings (id, tenant_id, lease_id, applicant_name, provider, created_by) VALUES (?,?,?,?,?,?)",
                id, t.getValue(), leaseId, applicant.trim(), provider == null || provider.isBlank() ? null : provider.trim(), user);
        return id;
    }

    @Transactional
    public void decideScreening(TenantId t, UUID id, String status, Integer score, String reportRef, String notes, UUID user) {
        String s = status == null ? "" : status.trim().toUpperCase();
        if (!Set.of("PASSED", "FAILED", "WAIVED").contains(s)) throw bad("Decision is PASSED, FAILED or WAIVED.", "STATUS");
        if (score != null && (score < 0 || score > 1000)) throw bad("The score is 0 to 1000.", "SCORE");
        if (s.equals("WAIVED") && (notes == null || notes.isBlank())) throw bad("Say why the screening is waived.", "NOTES");
        int n = jdbc.update("UPDATE property_screenings SET status = ?, score = ?, report_ref = ?, notes = ?, decided_by = ?, decided_at = NOW() WHERE id = ? AND tenant_id = ?",
                s, score, reportRef, notes == null ? null : (notes.length() > 1000 ? notes.substring(0, 1000) : notes), user, id, t.getValue());
        if (n == 0) throw new ResourceNotFoundException("Screening", id.toString());
    }

    public List<Screening> screenings(TenantId t) {
        PropertyScopeService.Limit lim = scope.byLease(t, "lease_id");
        java.util.List<Object> args = new java.util.ArrayList<>(java.util.List.of(t.getValue()));
        args.addAll(lim.args());
        return jdbc.query("SELECT id, lease_id, applicant_name, provider, score, report_ref, notes, status, created_at, decided_at FROM property_screenings WHERE tenant_id = ?" + lim.sql() + " ORDER BY created_at DESC LIMIT 300",
                (rs, i) -> new Screening(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), (Integer) rs.getObject(5), rs.getString(6),
                        rs.getString(7), rs.getString(8), rs.getTimestamp(9).toLocalDateTime().toLocalDate(), rs.getTimestamp(10) == null ? null : rs.getTimestamp(10).toLocalDateTime().toLocalDate()), args.toArray());
    }
}
