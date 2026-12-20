package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.SchemeRules;
import za.co.handyflow.platform.property.domain.model.UtilityRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/** Community schemes: members and quotas, the yearly budget, monthly and special levies, receipts and arrears (PR-32). Levies are kept in the scheme's own member accounts, not in the lease ledger. */
@Service
@RequiredArgsConstructor
public class PropertySchemeService {

    public record Scheme(UUID id, UUID propertyId, String name, BigDecimal quotaTotal, String quotaProblem, int members) {}
    public record Member(UUID id, UUID unitId, String unit, String name, String email, String phone, BigDecimal quota, boolean active, BigDecimal charges, BigDecimal receipts, BigDecimal balance, int monthsInArrears) {}
    public record MemberRequest(UUID unitId, String name, String email, String phone, BigDecimal quota) {}
    public record BudgetLine(UUID id, String line, String kind, BigDecimal amount) {}
    public record Budget(int year, List<BudgetLine> lines, BigDecimal operating, BigDecimal reserve) {}
    public record BudgetRequest(String line, String kind, BigDecimal amount) {}
    public record LevyResult(int year, int month, int raised, int alreadyRaised, BigDecimal total) {}
    public record SpecialRequest(int year, int month, BigDecimal total, String reason) {}
    public record Statement(Member member, List<Map<String, Object>> lines) {}
    public record ReceiptRequest(UUID memberId, LocalDate paidOn, BigDecimal amount, String reference) {}

    private final JdbcTemplate jdbc;

    // ── Scheme and members ──────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Scheme scheme(TenantId t, UUID propertyId) {
        List<Scheme> r = jdbc.query("SELECT id, property_id, name FROM property_schemes WHERE tenant_id = ? AND property_id = ?",
                (rs, i) -> new Scheme(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), BigDecimal.ZERO, null, 0), t.getValue(), propertyId);
        if (r.isEmpty()) return null;
        List<BigDecimal> q = jdbc.queryForList("SELECT quota FROM property_scheme_members WHERE scheme_id = ? AND active", BigDecimal.class, r.get(0).id());
        BigDecimal sum = q.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Scheme(r.get(0).id(), propertyId, r.get(0).name(), sum, SchemeRules.quotaProblem(q), q.size());
    }

    @Transactional
    public Scheme create(TenantId t, UUID propertyId, String name) {
        if (jdbc.queryForObject("SELECT count(*) FROM properties WHERE id = ? AND tenant_id = ?", Integer.class, propertyId, t.getValue()) == 0) throw new ResourceNotFoundException("Property", propertyId.toString());
        if (name == null || name.trim().length() < 2) throw bad("Give the scheme a name.", "NAME");
        try { jdbc.update("INSERT INTO property_schemes (id, tenant_id, property_id, name) VALUES (?,?,?,?)", UUID.randomUUID(), t.getValue(), propertyId, name.trim()); }
        catch (org.springframework.dao.DuplicateKeyException e) { throw new HandyFlowException("This property is already a scheme.", HttpStatus.CONFLICT, "SCHEME_EXISTS"); }
        return scheme(t, propertyId);
    }

    @Transactional(readOnly = true)
    public List<Member> members(TenantId t, UUID schemeId) {
        require(t, schemeId);
        BigDecimal monthly = monthlyTotal(schemeId, LocalDate.now().getYear());
        BigDecimal qsum = jdbc.queryForObject("SELECT COALESCE(SUM(quota), 0) FROM property_scheme_members WHERE scheme_id = ? AND active", BigDecimal.class, schemeId);
        return jdbc.query("""
                SELECT m.id, m.unit_id, u.unit_number, m.name, m.email, m.phone, m.quota, m.active,
                       COALESCE((SELECT SUM(c.amount) FROM property_scheme_charges c WHERE c.member_id = m.id), 0),
                       COALESCE((SELECT SUM(r.amount) FROM property_scheme_receipts r WHERE r.member_id = m.id), 0)
                  FROM property_scheme_members m JOIN property_units u ON u.id = m.unit_id WHERE m.scheme_id = ? ORDER BY u.unit_number""",
                (rs, i) -> {
                    BigDecimal bal = SchemeRules.balance(rs.getBigDecimal(9), rs.getBigDecimal(10));
                    BigDecimal share = qsum.signum() == 0 ? BigDecimal.ZERO : monthly.multiply(rs.getBigDecimal(7)).divide(qsum, 2, java.math.RoundingMode.HALF_UP);
                    return new Member(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBigDecimal(7), rs.getBoolean(8),
                            rs.getBigDecimal(9), rs.getBigDecimal(10), bal, SchemeRules.monthsInArrears(bal, share));
                }, schemeId);
    }

    @Transactional
    public List<Member> addMember(TenantId t, UUID schemeId, MemberRequest r) {
        UUID property = require(t, schemeId);
        if (r.name() == null || r.name().trim().length() < 2) throw bad("Enter the member's name.", "NAME");
        if (r.quota() == null || r.quota().signum() <= 0 || r.quota().compareTo(new BigDecimal("100")) > 0) throw bad("The participation quota is more than 0 and not more than 100.", "QUOTA");
        Integer own = jdbc.queryForObject("SELECT count(*) FROM property_units WHERE id = ? AND property_id = ? AND tenant_id = ?", Integer.class, r.unitId(), property, t.getValue());
        if (own == null || own == 0) throw bad("That unit is not in this scheme's property.", "UNIT");
        try {
            jdbc.update("INSERT INTO property_scheme_members (id, tenant_id, scheme_id, unit_id, name, email, phone, quota) VALUES (?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), t.getValue(), schemeId, r.unitId(), r.name().trim(), blank(r.email()), blank(r.phone()), r.quota());
        } catch (org.springframework.dao.DuplicateKeyException e) { throw new HandyFlowException("That unit already has a member.", HttpStatus.CONFLICT, "MEMBER_EXISTS"); }
        return members(t, schemeId);
    }

    // ── Budget ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Budget budget(TenantId t, UUID schemeId, int year) {
        require(t, schemeId);
        List<BudgetLine> lines = jdbc.query("SELECT id, line, kind, amount FROM property_scheme_budgets WHERE scheme_id = ? AND year = ? ORDER BY kind, line",
                (rs, i) -> new BudgetLine(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)), schemeId, year);
        BigDecimal op = lines.stream().filter(l -> "OPERATING".equals(l.kind())).map(BudgetLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal rv = lines.stream().filter(l -> "RESERVE".equals(l.kind())).map(BudgetLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Budget(year, lines, op, rv);
    }

    @Transactional
    public Budget saveLine(TenantId t, UUID schemeId, int year, BudgetRequest r) {
        require(t, schemeId);
        if (r.line() == null || r.line().trim().length() < 2) throw bad("Name the budget line.", "LINE");
        if (r.amount() == null || r.amount().signum() < 0) throw bad("The amount cannot be negative.", "AMOUNT");
        String kind = "RESERVE".equalsIgnoreCase(r.kind()) ? "RESERVE" : "OPERATING";
        Integer raised = jdbc.queryForObject("SELECT count(*) FROM property_scheme_charges WHERE scheme_id = ? AND year = ? AND kind IN ('LEVY','RESERVE')", Integer.class, schemeId, year);
        if (raised != null && raised > 0) throw new HandyFlowException("Levies for " + year + " have already been raised, so the budget is fixed. Use a special levy for extra money.", HttpStatus.CONFLICT, "BUDGET_LOCKED");
        jdbc.update("""
                INSERT INTO property_scheme_budgets (id, tenant_id, scheme_id, year, line, kind, amount) VALUES (?,?,?,?,?,?,?)
                ON CONFLICT (scheme_id, year, line) DO UPDATE SET kind = EXCLUDED.kind, amount = EXCLUDED.amount""", UUID.randomUUID(), t.getValue(), schemeId, year, r.line().trim(), kind, r.amount());
        return budget(t, schemeId, year);
    }

    // ── Levies ──────────────────────────────────────────────────────────────

    /** Raises the month's levy (and reserve levy) for every active member by their quota. Safe to press twice: a member is charged once per month. */
    @Transactional
    public LevyResult raiseMonth(TenantId t, UUID schemeId, int year, int month, UUID user) {
        require(t, schemeId);
        if (month < 1 || month > 12) throw bad("Choose a month from 1 to 12.", "MONTH");
        List<Map<String, Object>> members = jdbc.queryForList("SELECT id, quota FROM property_scheme_members WHERE scheme_id = ? AND active ORDER BY id", schemeId);
        String quota = SchemeRules.quotaProblem(members.stream().map(m -> (BigDecimal) m.get("quota")).toList());
        if (quota != null) throw bad(quota, "QUOTA");
        Budget b = budget(t, schemeId, year);
        if (b.operating().signum() <= 0 && b.reserve().signum() <= 0) throw bad("Enter the budget for " + year + " first.", "NO_BUDGET");
        List<BigDecimal> weights = members.stream().map(m -> (BigDecimal) m.get("quota")).toList();
        int raised = 0, already = 0; BigDecimal total = BigDecimal.ZERO;
        for (String kind : List.of("LEVY", "RESERVE")) {
            BigDecimal annual = "LEVY".equals(kind) ? b.operating() : b.reserve();
            if (annual.signum() <= 0) continue;
            BigDecimal monthTotal = SchemeRules.monthAmount(annual, month);
            if (monthTotal.signum() <= 0) continue;
            List<BigDecimal> shares = UtilityRules.apportion(monthTotal, weights);
            for (int i = 0; i < members.size(); i++) {
                if (shares.get(i).signum() <= 0) continue;
                int n = jdbc.update("""
                        INSERT INTO property_scheme_charges (id, tenant_id, scheme_id, member_id, year, month, kind, seq, description, amount, created_by) VALUES (?,?,?,?,?,?,?,0,?,?,?)
                        ON CONFLICT (member_id, year, month, kind, seq) DO NOTHING""", UUID.randomUUID(), t.getValue(), schemeId, members.get(i).get("id"), year, month, kind,
                        ("LEVY".equals(kind) ? "Levy " : "Reserve fund levy ") + year + "-" + String.format("%02d", month), shares.get(i), user);
                if (n == 1) { raised++; total = total.add(shares.get(i)); } else already++;
            }
        }
        return new LevyResult(year, month, raised, already, total);
    }

    /** A one-off levy for something the members agreed, shared by quota. Each call is a new numbered levy in that month. */
    @Transactional
    public LevyResult special(TenantId t, UUID schemeId, SpecialRequest r, UUID user) {
        require(t, schemeId);
        String problem = SchemeRules.specialProblem(r.total(), r.reason());
        if (problem != null) throw bad(problem, "SPECIAL");
        if (r.month() < 1 || r.month() > 12) throw bad("Choose a month from 1 to 12.", "MONTH");
        List<Map<String, Object>> members = jdbc.queryForList("SELECT id, quota FROM property_scheme_members WHERE scheme_id = ? AND active ORDER BY id", schemeId);
        String quota = SchemeRules.quotaProblem(members.stream().map(m -> (BigDecimal) m.get("quota")).toList());
        if (quota != null) throw bad(quota, "QUOTA");
        Integer seq = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM property_scheme_charges WHERE scheme_id = ? AND year = ? AND month = ? AND kind = 'SPECIAL'", Integer.class, schemeId, r.year(), r.month());
        List<BigDecimal> shares = UtilityRules.apportion(r.total().setScale(2), members.stream().map(m -> (BigDecimal) m.get("quota")).toList());
        int raised = 0;
        for (int i = 0; i < members.size(); i++) {
            if (shares.get(i).signum() <= 0) continue;
            jdbc.update("INSERT INTO property_scheme_charges (id, tenant_id, scheme_id, member_id, year, month, kind, seq, description, amount, created_by) VALUES (?,?,?,?,?,?,'SPECIAL',?,?,?,?)",
                    UUID.randomUUID(), t.getValue(), schemeId, members.get(i).get("id"), r.year(), r.month(), seq, "Special levy: " + r.reason().trim(), shares.get(i), user);
            raised++;
        }
        return new LevyResult(r.year(), r.month(), raised, 0, r.total().setScale(2));
    }

    // ── Receipts and statements ─────────────────────────────────────────────

    @Transactional
    public List<Member> receipt(TenantId t, UUID schemeId, ReceiptRequest r, UUID user) {
        require(t, schemeId);
        if (r.amount() == null || r.amount().signum() <= 0) throw bad("Enter the amount received.", "AMOUNT");
        if (r.paidOn() == null || r.paidOn().isAfter(LocalDate.now())) throw bad("The date received cannot be in the future.", "DATE");
        if (jdbc.queryForObject("SELECT count(*) FROM property_scheme_members WHERE id = ? AND scheme_id = ?", Integer.class, r.memberId(), schemeId) == 0) throw new ResourceNotFoundException("Member", String.valueOf(r.memberId()));
        jdbc.update("INSERT INTO property_scheme_receipts (id, tenant_id, scheme_id, member_id, paid_on, amount, reference, created_by) VALUES (?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), t.getValue(), schemeId, r.memberId(), Date.valueOf(r.paidOn()), r.amount(), blank(r.reference()), user);
        return members(t, schemeId);
    }

    @Transactional(readOnly = true)
    public Statement statement(TenantId t, UUID schemeId, UUID memberId) {
        Member m = members(t, schemeId).stream().filter(x -> x.id().equals(memberId)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Member", memberId.toString()));
        List<Map<String, Object>> lines = jdbc.queryForList("""
                SELECT make_date(year, month, 1) AS date, description, amount AS charge, NULL::numeric AS receipt FROM property_scheme_charges WHERE member_id = ?
                UNION ALL SELECT paid_on, COALESCE('Payment ' || reference, 'Payment'), NULL, amount FROM property_scheme_receipts WHERE member_id = ? ORDER BY 1""", memberId, memberId);
        return new Statement(m, lines);
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private BigDecimal monthlyTotal(UUID schemeId, int year) {
        BigDecimal annual = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM property_scheme_budgets WHERE scheme_id = ? AND year = ?", BigDecimal.class, schemeId, year);
        return SchemeRules.monthAmount(annual, 1);
    }

    /** Returns the scheme's property id, and checks the scheme belongs to this tenant. */
    private UUID require(TenantId t, UUID schemeId) {
        List<UUID> r = jdbc.queryForList("SELECT property_id FROM property_schemes WHERE id = ? AND tenant_id = ?", UUID.class, schemeId, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Scheme", String.valueOf(schemeId));
        return r.get(0);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
}
