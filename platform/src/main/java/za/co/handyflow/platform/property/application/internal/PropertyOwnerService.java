package za.co.handyflow.platform.property.application.internal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.OwnerDeductionLine;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.OwnerStatementInput;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.OwnerUnitLine;
import za.co.handyflow.platform.property.domain.model.OwnerStatementRules;
import za.co.handyflow.platform.shared.*;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/** Property owners of an agency: owner details, costs paid for them, monthly owner statements and the trust summary (PR-11). */
@Service
@RequiredArgsConstructor
public class PropertyOwnerService {

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final FieldEncryptionService encryption;
    private final TenantSequenceService sequences;
    private final InvoiceVat companyVat;
    private final PropertyOwnerGlService gl;
    private final PropertyOwnerBankService bank;
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    public record Owner(UUID id, String name, String email, String phone, String address, String vatNumber, String bankName, String branchCode,
                        String accountMasked, BigDecimal commissionPercent, boolean commissionVat, BigDecimal reservePerMonth, boolean active, int properties) {}
    public record OwnerRequest(String name, String email, String phone, String address, String vatNumber, String bankName, String branchCode,
                               String accountNumber, BigDecimal commissionPercent, Boolean commissionVat, BigDecimal reservePerMonth, Boolean active) {}
    public record Expense(UUID id, UUID ownerId, LocalDate date, String description, String supplier, String invoiceRef, BigDecimal excl, BigDecimal vat, UUID statementId) {}
    public record ExpenseRequest(UUID ownerId, UUID propertyId, LocalDate date, String description, String supplier, String invoiceRef, BigDecimal amountExcl, BigDecimal vat) {}
    public record StatementRow(UUID id, UUID ownerId, String owner, int year, int month, String number, BigDecimal collected, BigDecimal commission, BigDecimal expenses,
                               BigDecimal reserve, BigDecimal payout, BigDecimal carriedForward, String status, LocalDate paidOn) {}
    public record TrustRow(UUID ownerId, String owner, BigDecimal payoutsOwing, BigDecimal reservesHeld, BigDecimal depositsHeld, BigDecimal thisMonthCollected, BigDecimal required) {}

    public record PropertyOwnerRow(UUID propertyId, String name, UUID ownerId) {}

    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }

    // ── owners ────────────────────────────────────────────────────────────────

    public List<Owner> owners(TenantId t) {
        return jdbc.query("""
                SELECT o.id, o.name, o.email, o.phone, o.address, o.vat_number, o.bank_name, o.branch_code, o.account_number, o.commission_pct, o.commission_vat,
                       o.reserve_per_month, o.active, (SELECT count(*) FROM properties p WHERE p.owner_id = o.id)
                  FROM property_owners o WHERE o.tenant_id = ? ORDER BY o.active DESC, o.name""",
                (rs, i) -> new Owner(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                        rs.getString(9) == null ? null : "****" + last4(rs.getString(9)), rs.getBigDecimal(10), rs.getBoolean(11), rs.getBigDecimal(12), rs.getBoolean(13), rs.getInt(14)), t.getValue());
    }

    private String last4(String stored) {
        String a = EncryptedValue.isEncrypted(stored) ? encryption.decrypt(EncryptedValue.unwrap(stored)) : stored;
        return a.length() <= 4 ? a : a.substring(a.length() - 4);
    }

    private void check(OwnerRequest r) {
        if (r.name() == null || r.name().isBlank()) throw bad("The owner's name is needed.", "NAME");
        if (r.commissionPercent() == null || r.commissionPercent().signum() < 0 || r.commissionPercent().compareTo(BigDecimal.valueOf(100)) > 0) throw bad("Commission is 0 to 100 percent.", "COMMISSION");
        if (r.reservePerMonth() != null && r.reservePerMonth().signum() < 0) throw bad("The reserve cannot be negative.", "RESERVE");
        if (r.branchCode() != null && !r.branchCode().isBlank() && !r.branchCode().trim().matches("\\d{6}")) throw bad("The branch code is six digits.", "BRANCH");
        if (r.accountNumber() != null && !r.accountNumber().isBlank() && !r.accountNumber().trim().matches("\\d{6,16}")) throw bad("The account number is 6 to 16 digits.", "ACCOUNT");
    }

    @Transactional
    public UUID addOwner(TenantId t, OwnerRequest r) {
        check(r);
        UUID id = UUID.randomUUID();
        // Bank details are not saved here. They wait for a second person to approve them (PR-26).
        jdbc.update("""
                INSERT INTO property_owners (id, tenant_id, name, email, phone, address, vat_number, commission_pct, commission_vat, reserve_per_month)
                VALUES (?,?,?,?,?,?,?,?,?,?)""", id, t.getValue(), r.name().trim(), blank(r.email()), blank(r.phone()), blank(r.address()), blank(r.vatNumber()),
                r.commissionPercent(), Boolean.TRUE.equals(r.commissionVat()), r.reservePerMonth() == null ? BigDecimal.ZERO : r.reservePerMonth());
        if (blank(r.bankName()) != null || blank(r.branchCode()) != null || blank(r.accountNumber()) != null) bank.request(t, id, r.bankName(), r.branchCode(), r.accountNumber(), currentUser());
        return id;
    }

    private static UUID currentUser() { try { return za.co.handyflow.platform.shared.TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    /** Changes an owner. Bank details that differ from what is on file are not applied here: they wait for a second person to approve them (PR-26). */
    @Transactional
    public void updateOwner(TenantId t, UUID id, OwnerRequest r) {
        check(r);
        List<Map<String, Object>> cur = jdbc.queryForList("SELECT bank_name, branch_code, account_number FROM property_owners WHERE id = ? AND tenant_id = ?", id, t.getValue());
        if (cur.isEmpty()) throw new ResourceNotFoundException("Owner", id.toString());
        String storedAcct = (String) cur.get(0).get("account_number");
        String plainOld = storedAcct == null ? null : (EncryptedValue.isEncrypted(storedAcct) ? encryption.decrypt(EncryptedValue.unwrap(storedAcct)) : storedAcct);
        if (za.co.handyflow.platform.property.domain.model.OwnerBankRules.changed((String) cur.get(0).get("bank_name"), (String) cur.get(0).get("branch_code"), plainOld,
                r.bankName(), r.branchCode(), r.accountNumber()))
            bank.request(t, id, r.bankName(), r.branchCode(), r.accountNumber(), currentUser());
        int n = jdbc.update("""
                UPDATE property_owners SET name = ?, email = ?, phone = ?, address = ?, vat_number = ?,
                       commission_pct = ?, commission_vat = ?, reserve_per_month = ?, active = COALESCE(?, active)
                 WHERE id = ? AND tenant_id = ?""", r.name().trim(), blank(r.email()), blank(r.phone()), blank(r.address()), blank(r.vatNumber()),
                r.commissionPercent(), Boolean.TRUE.equals(r.commissionVat()), r.reservePerMonth() == null ? BigDecimal.ZERO : r.reservePerMonth(), r.active(), id, t.getValue());
        if (n == 0) throw new ResourceNotFoundException("Owner", id.toString());
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    public List<PropertyOwnerRow> propertyOwners(TenantId t) {
        return jdbc.query("SELECT id, name, owner_id FROM properties WHERE tenant_id = ? AND deleted_at IS NULL ORDER BY name",
                (rs, i) -> new PropertyOwnerRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class)), t.getValue());
    }

    @Transactional
    public void assignProperty(TenantId t, UUID propertyId, UUID ownerId) {
        if (ownerId != null) owner(t, ownerId);
        int n = jdbc.update("UPDATE properties SET owner_id = ? WHERE id = ? AND tenant_id = ?", ownerId, propertyId, t.getValue());
        if (n == 0) throw new ResourceNotFoundException("Property", propertyId.toString());
    }

    private Map<String, Object> owner(TenantId t, UUID id) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT * FROM property_owners WHERE id = ? AND tenant_id = ?", id, t.getValue());
        if (l.isEmpty()) throw new ResourceNotFoundException("Owner", id.toString());
        return l.get(0);
    }

    // ── costs paid for owners ─────────────────────────────────────────────────

    @Transactional
    public UUID addExpense(TenantId t, ExpenseRequest r, UUID user) {
        owner(t, r.ownerId());
        if (r.description() == null || r.description().isBlank()) throw bad("Say what the cost was for.", "DESCRIPTION");
        if (r.amountExcl() == null || r.amountExcl().signum() <= 0) throw bad("The amount must be more than zero.", "AMOUNT");
        if (r.vat() != null && r.vat().signum() < 0) throw bad("VAT cannot be negative.", "VAT");
        if (r.date() == null || r.date().isAfter(LocalDate.now())) throw bad("Give the date of the cost (not in the future).", "DATE");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO property_owner_expenses (id, tenant_id, owner_id, property_id, expense_date, description, supplier, invoice_ref, amount_excl, vat, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), r.ownerId(), r.propertyId(), Date.valueOf(r.date()), r.description().trim(), blank(r.supplier()), blank(r.invoiceRef()), r.amountExcl(),
                r.vat() == null ? BigDecimal.ZERO : r.vat(), user);
        return id;
    }

    public List<Expense> expenses(TenantId t, UUID ownerId, boolean openOnly) {
        return jdbc.query("""
                SELECT id, owner_id, expense_date, description, supplier, invoice_ref, amount_excl, vat, statement_id FROM property_owner_expenses
                 WHERE tenant_id = ? AND (?::uuid IS NULL OR owner_id = ?) AND (NOT ? OR statement_id IS NULL) ORDER BY expense_date DESC LIMIT 500""",
                (rs, i) -> new Expense(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getObject(9, UUID.class)), t.getValue(), ownerId, ownerId, openOnly);
    }

    @Transactional
    public void deleteExpense(TenantId t, UUID id) {
        int n = jdbc.update("DELETE FROM property_owner_expenses WHERE id = ? AND tenant_id = ? AND statement_id IS NULL", id, t.getValue());
        if (n == 0) throw new HandyFlowException("The cost is already on an issued statement, or does not exist", HttpStatus.CONFLICT, "STATE");
    }

    // ── statements ────────────────────────────────────────────────────────────

    /** Works out (or re-works) the draft statement for an owner and month. An issued statement cannot be redone. */
    @Transactional
    public UUID prepare(TenantId t, UUID ownerId, int year, int month) {
        Map<String, Object> o = owner(t, ownerId);
        YearMonth ym;
        try { ym = YearMonth.of(year, month); } catch (RuntimeException e) { throw bad("That month is not valid.", "MONTH"); }
        if (ym.atDay(1).isAfter(LocalDate.now())) throw bad("That month has not started.", "MONTH");
        List<Map<String, Object>> existing = jdbc.queryForList("SELECT id, status FROM property_owner_statements WHERE owner_id = ? AND period_year = ? AND period_month = ?", ownerId, year, month);
        if (!existing.isEmpty() && !"DRAFT".equals(existing.get(0).get("status")))
            throw new HandyFlowException("That month's statement is already issued.", HttpStatus.CONFLICT, "ISSUED");
        LocalDate from = ym.atDay(1), to = ym.atEndOfMonth();

        List<OwnerUnitLine> units = jdbc.query("""
                SELECT u.unit_number, l.lessee_name,
                       COALESCE((SELECT SUM(c.amount) FROM lease_transactions c WHERE c.lease_id = l.id AND c.tx_type = 'CHARGE' AND c.reversed = FALSE AND c.charge_type <> 'DEPOSIT' AND c.due_date BETWEEN ? AND ?), 0),
                       COALESCE((SELECT SUM(a.amount) FROM lease_allocations a JOIN lease_transactions c ON c.id = a.charge_id JOIN lease_transactions r ON r.id = a.receipt_id
                                  WHERE c.lease_id = l.id AND a.reversed = FALSE AND r.reversed = FALSE AND r.tx_type = 'RECEIPT' AND c.charge_type <> 'DEPOSIT' AND r.tx_date BETWEEN ? AND ?), 0),
                       COALESCE((SELECT SUM(c.amount - COALESCE((SELECT SUM(x.amount) FROM lease_allocations x WHERE x.charge_id = c.id AND x.reversed = FALSE), 0))
                                   FROM lease_transactions c WHERE c.lease_id = l.id AND c.tx_type = 'CHARGE' AND c.reversed = FALSE AND c.charge_type <> 'DEPOSIT' AND c.due_date <= ?), 0)
                  FROM leases l JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                 WHERE l.tenant_id = ? AND p.owner_id = ? AND l.deleted_at IS NULL AND l.start_date <= ? AND (l.status = 'ACTIVE' OR l.end_date >= ?)
                 ORDER BY u.unit_number""",
                (rs, i) -> new OwnerUnitLine(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5).max(BigDecimal.ZERO)),
                Date.valueOf(from), Date.valueOf(to), Date.valueOf(from), Date.valueOf(to), Date.valueOf(to), t.getValue(), ownerId, Date.valueOf(to), Date.valueOf(from));
        BigDecimal collected = units.stream().map(OwnerUnitLine::collected).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<OwnerDeductionLine> costs = jdbc.query("""
                SELECT expense_date, description, supplier, amount_excl, vat FROM property_owner_expenses
                 WHERE tenant_id = ? AND owner_id = ? AND statement_id IS NULL AND expense_date <= ? ORDER BY expense_date""",
                (rs, i) -> new OwnerDeductionLine(rs.getDate(1).toLocalDate(), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5)), t.getValue(), ownerId, Date.valueOf(to));
        BigDecimal expenses = costs.stream().map(c -> c.excl().add(c.vat())).reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal bf = jdbc.query("""
                SELECT carried_forward FROM property_owner_statements WHERE owner_id = ? AND status <> 'DRAFT' AND (period_year, period_month) < (?, ?) ORDER BY period_year DESC, period_month DESC LIMIT 1""",
                rs -> rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO, ownerId, year, month);
        var r = OwnerStatementRules.compute(collected, (BigDecimal) o.get("commission_pct"), (Boolean) o.get("commission_vat"), companyVat.tickedRate(t, LocalDate.now(), true), expenses,
                (BigDecimal) o.get("reserve_per_month"), bf);

        String detail;
        try { detail = mapper.writeValueAsString(Map.of("units", units, "costs", costs)); }
        catch (JsonProcessingException e) { throw new HandyFlowException("Could not save the statement", HttpStatus.INTERNAL_SERVER_ERROR, "SAVE"); }
        if (!existing.isEmpty()) jdbc.update("DELETE FROM property_owner_statements WHERE id = ?", existing.get(0).get("id"));
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO property_owner_statements (id, tenant_id, owner_id, period_year, period_month, collected, commission_excl, commission_vat, expenses, brought_forward,
                                                       reserve_held, payout, carried_forward, detail) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                id, t.getValue(), ownerId, year, month, collected, r.commissionExcl(), r.commissionVat(), expenses, bf, r.reserve(), r.payout(), r.carriedForward(), detail);
        return id;
    }

    /** Issues a draft: it gets a number, the costs on it are locked to it, and it can no longer be redone. */
    @Transactional
    public StatementRow issue(TenantId t, UUID id, UUID user) {
        Map<String, Object> s = statementRaw(t, id);
        if (!"DRAFT".equals(s.get("status"))) throw new HandyFlowException("This statement is already issued.", HttpStatus.CONFLICT, "ISSUED");
        UUID ownerId = (UUID) s.get("owner_id");
        int y = (Integer) s.get("period_year"), m = (Integer) s.get("period_month");
        String number = "OS-" + y + "-" + String.format("%05d", sequences.nextValue(t, "property-owner-statement"));
        jdbc.update("UPDATE property_owner_statements SET status = 'ISSUED', number = ?, issued_at = NOW(), issued_by = ? WHERE id = ?", number, user, id);
        jdbc.update("UPDATE property_owner_expenses SET statement_id = ? WHERE tenant_id = ? AND owner_id = ? AND statement_id IS NULL AND expense_date <= ?",
                id, t.getValue(), ownerId, Date.valueOf(YearMonth.of(y, m).atEndOfMonth()));
        gl.onIssued(t, id);
        return statements(t, null, id).get(0);
    }

    @Transactional
    public void markPaid(TenantId t, UUID id, LocalDate paidOn, String reference, UUID bankAccountId) {
        Map<String, Object> s = statementRaw(t, id);
        if (!"ISSUED".equals(s.get("status"))) throw new HandyFlowException("Only an issued statement can be marked paid.", HttpStatus.CONFLICT, "STATE");
        if (((BigDecimal) s.get("payout")).signum() <= 0) throw bad("There is nothing to pay on this statement.", "NOTHING");
        if (paidOn == null || paidOn.isAfter(LocalDate.now())) throw bad("Give the date the owner was paid (not in the future).", "DATE");
        bank.requirePayable(t, (UUID) s.get("owner_id"));
        jdbc.update("UPDATE property_owner_statements SET status = 'PAID', paid_on = ?, paid_reference = ? WHERE id = ?", Date.valueOf(paidOn), blank(reference), id);
        gl.onPaid(t, id, bankAccountId);
    }

    public List<StatementRow> statements(TenantId t, UUID ownerId, UUID statementId) {
        return jdbc.query("""
                SELECT s.id, s.owner_id, o.name, s.period_year, s.period_month, s.number, s.collected, s.commission_excl + s.commission_vat, s.expenses, s.reserve_held, s.payout,
                       s.carried_forward, s.status, s.paid_on FROM property_owner_statements s JOIN property_owners o ON o.id = s.owner_id
                 WHERE s.tenant_id = ? AND (?::uuid IS NULL OR s.owner_id = ?) AND (?::uuid IS NULL OR s.id = ?) ORDER BY s.period_year DESC, s.period_month DESC, o.name LIMIT 300""",
                (rs, i) -> new StatementRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4), rs.getInt(5), rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
                        rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12), rs.getString(13), rs.getDate(14) == null ? null : rs.getDate(14).toLocalDate()),
                t.getValue(), ownerId, ownerId, statementId, statementId);
    }

    private Map<String, Object> statementRaw(TenantId t, UUID id) {
        List<Map<String, Object>> l = jdbc.queryForList("SELECT * FROM property_owner_statements WHERE id = ? AND tenant_id = ?", id, t.getValue());
        if (l.isEmpty()) throw new ResourceNotFoundException("Owner statement", id.toString());
        return l.get(0);
    }

    /** Everything the PDF needs, read from the saved statement (so an issued one never changes). */
    public OwnerStatementInput pdfInput(TenantId t, UUID id) {
        Map<String, Object> s = statementRaw(t, id);
        Map<String, Object> o = owner(t, (UUID) s.get("owner_id"));
        List<OwnerUnitLine> units; List<OwnerDeductionLine> costs;
        try {
            Map<String, Object> d = mapper.readValue((String) s.get("detail"), new TypeReference<Map<String, Object>>() {});
            units = mapper.convertValue(d.get("units"), new TypeReference<List<OwnerUnitLine>>() {});
            costs = mapper.convertValue(d.get("costs"), new TypeReference<List<OwnerDeductionLine>>() {});
        } catch (JsonProcessingException | IllegalArgumentException e) { throw new HandyFlowException("The saved statement could not be read", HttpStatus.INTERNAL_SERVER_ERROR, "READ"); }
        int y = (Integer) s.get("period_year"), m = (Integer) s.get("period_month");
        BigDecimal[] ytd = jdbc.queryForObject("""
                SELECT COALESCE(SUM(collected),0), COALESCE(SUM(commission_excl + commission_vat),0), COALESCE(SUM(CASE WHEN status = 'PAID' THEN payout ELSE 0 END),0)
                  FROM property_owner_statements WHERE owner_id = ? AND period_year = ? AND period_month <= ? AND status <> 'DRAFT'""",
                (rs, i) -> new BigDecimal[]{rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3)}, s.get("owner_id"), y, m);
        List<String> lines = new ArrayList<>();
        if (o.get("address") != null) lines.add((String) o.get("address"));
        if (o.get("email") != null) lines.add((String) o.get("email"));
        if (o.get("vat_number") != null) lines.add("VAT no. " + o.get("vat_number"));
        String number = s.get("number") == null ? "DRAFT" : (String) s.get("number");
        java.sql.Date paid = (java.sql.Date) s.get("paid_on");
        return new OwnerStatementInput(number, (String) o.get("name"), lines, y, m, (BigDecimal) s.get("collected"), (BigDecimal) s.get("commission_excl"), (BigDecimal) s.get("commission_vat"),
                (BigDecimal) s.get("expenses"), (BigDecimal) s.get("brought_forward"), (BigDecimal) s.get("reserve_held"), (BigDecimal) s.get("payout"), (BigDecimal) s.get("carried_forward"),
                "PAID".equals(s.get("status")), paid == null ? null : paid.toLocalDate(), (String) s.get("paid_reference"), units, costs, ytd[0], ytd[1], ytd[2]);
    }

    public boolean isDraft(TenantId t, UUID id) { return "DRAFT".equals(statementRaw(t, id).get("status")); }

    // ── trust ─────────────────────────────────────────────────────────────────

    /**
     * What the agency must be holding in its trust account for each owner: payouts issued but not paid, reserves held back, tenant deposits held
     * on the owner's leases, and the rent collected this month that is not yet on an issued statement. Compare the total with the bank balance.
     */
    public List<TrustRow> trust(TenantId t, LocalDate today) {
        YearMonth ym = YearMonth.from(today);
        List<TrustRow> out = new ArrayList<>();
        for (Owner o : owners(t)) {
            BigDecimal owing = jdbc.queryForObject("SELECT COALESCE(SUM(payout),0) FROM property_owner_statements WHERE owner_id = ? AND status = 'ISSUED'", BigDecimal.class, o.id());
            BigDecimal reserves = jdbc.queryForObject("SELECT COALESCE(SUM(reserve_held),0) FROM property_owner_statements WHERE owner_id = ? AND status <> 'DRAFT'", BigDecimal.class, o.id());
            BigDecimal deposits = BigDecimal.ZERO;
            for (UUID lease : jdbc.queryForList("""
                    SELECT l.id FROM leases l JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                     WHERE l.tenant_id = ? AND p.owner_id = ? AND l.deleted_at IS NULL AND l.status = 'ACTIVE'""", UUID.class, t.getValue(), o.id()))
                deposits = deposits.add(ledger.depositHeld(lease));
            BigDecimal month = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(a.amount),0) FROM lease_allocations a JOIN lease_transactions c ON c.id = a.charge_id JOIN lease_transactions r ON r.id = a.receipt_id
                      JOIN leases l ON l.id = c.lease_id JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                     WHERE p.owner_id = ? AND a.reversed = FALSE AND r.reversed = FALSE AND r.tx_type = 'RECEIPT' AND c.charge_type <> 'DEPOSIT' AND r.tx_date BETWEEN ? AND ?
                       AND NOT EXISTS (SELECT 1 FROM property_owner_statements s WHERE s.owner_id = p.owner_id AND s.status <> 'DRAFT' AND s.period_year = ? AND s.period_month = ?)""",
                    BigDecimal.class, o.id(), Date.valueOf(ym.atDay(1)), Date.valueOf(ym.atEndOfMonth()), ym.getYear(), ym.getMonthValue());
            out.add(new TrustRow(o.id(), o.name(), owing, reserves, deposits, month, owing.add(reserves).add(deposits).add(month)));
        }
        return out;
    }
}
