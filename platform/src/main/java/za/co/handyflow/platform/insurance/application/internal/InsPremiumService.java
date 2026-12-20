package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.model.PayablesRules;
import za.co.handyflow.platform.insurance.domain.model.PremiumRules;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.insurance.dto.InsPremiumDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Premium payment calendar: instalments follow the policy's term and frequency, and are marked paid by hand. Every query is tenant-scoped. */
@Service
@RequiredArgsConstructor
public class InsPremiumService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final String SELECT = """
            SELECT i.id, i.policy_id, p.policy_number, p.insurer_name, p.line_of_business, i.due_date, i.amount, i.status, i.paid_on, i.paid_amount, i.reference, i.recorded_name, i.posting_status, i.journal_number, i.posting_note, i.ap_bill_id, i.ap_bill_number,
                   (SELECT count(*) FROM ins_premium_releases r WHERE r.instalment_id = i.id) AS spread_months,
                   (SELECT count(*) FROM ins_premium_releases r WHERE r.instalment_id = i.id AND r.status = 'POSTED') AS released_months
            FROM ins_premium_instalments i JOIN ins_policies p ON p.id = i.policy_id WHERE i.tenant_id = ?
            """;

    private final JdbcTemplate jdbc;
    private final InsPolicyRepository policies;
    private final InsPolicyAudit audit;
    private final InsAccess access;
    private final InsPostingService posting;
    private final za.co.handyflow.platform.ap.application.ApFacade payables;

    private static LocalDate today() { return LocalDate.now(SAST); }

    // ── keeping the calendar in step with the policy ────────────────────────

    /**
     * Brings the calendar in line with a policy that was just created, renewed or changed. Only payments from today on are touched:
     * unpaid future ones are replaced, paid ones are kept, and nothing before today is invented, so capturing a policy that started
     * months ago does not start life with a pile of "overdue" payments.
     */
    public void rebuild(InsPolicy p) {
        UUID tenant = p.getTenantId().getValue();
        LocalDate today = today();
        if ("CANCELLED".equals(p.getStatus())) { cancelFrom(p); return; }
        if (!List.of("SCHEDULED", "ACTIVE", "LAPSED").contains(p.getStatus())) return;
        jdbc.update("UPDATE ins_premium_instalments SET status = 'CANCELLED' WHERE tenant_id = ? AND policy_id = ? AND status = 'DUE' AND due_date > ?", tenant, p.getId(), p.getExpiryDate());
        jdbc.update("DELETE FROM ins_premium_instalments WHERE tenant_id = ? AND policy_id = ? AND status = 'DUE' AND ap_bill_id IS NULL AND due_date >= ?", tenant, p.getId(), today);
        Set<LocalDate> taken = new HashSet<>(jdbc.queryForList("SELECT due_date FROM ins_premium_instalments WHERE tenant_id = ? AND policy_id = ?", LocalDate.class, tenant, p.getId()));
        for (PremiumRules.Slot s : PremiumRules.missing(PremiumRules.schedule(p.getStartDate(), p.getExpiryDate(), p.getPremiumFrequency(), p.getPremiumAmount()), taken)) {
            if (s.due().isBefore(today)) continue;
            jdbc.update("INSERT INTO ins_premium_instalments (id, tenant_id, policy_id, due_date, amount) VALUES (?,?,?,?,?)", UUID.randomUUID(), tenant, p.getId(), s.due(), s.amount());
        }
    }

    /** A cancelled policy owes nothing after its cancellation date. */
    public void cancelFrom(InsPolicy p) {
        LocalDate from = p.getCancelledDate() != null ? p.getCancelledDate() : today();
        jdbc.update("UPDATE ins_premium_instalments SET status = 'CANCELLED' WHERE tenant_id = ? AND policy_id = ? AND status = 'DUE' AND due_date > ?", p.getTenantId().getValue(), p.getId(), from);
    }

    // ── reading ──────────────────────────────────────────────────────────────

    private InstalmentResponse map(java.sql.ResultSet rs) throws java.sql.SQLException {
        LocalDate due = rs.getObject("due_date", LocalDate.class);
        String state = PremiumRules.state(rs.getString("status"), due, today());
        long overdue = "OVERDUE".equals(state) ? java.time.temporal.ChronoUnit.DAYS.between(due, today()) : 0;
        return new InstalmentResponse(rs.getObject("id", UUID.class), rs.getObject("policy_id", UUID.class), rs.getString("policy_number"), rs.getString("insurer_name"),
                rs.getString("line_of_business"), due, rs.getBigDecimal("amount"), state, rs.getObject("paid_on", LocalDate.class), rs.getBigDecimal("paid_amount"),
                rs.getString("reference"), rs.getString("recorded_name"), overdue, rs.getString("posting_status"), rs.getString("journal_number"), rs.getString("posting_note"), rs.getInt("spread_months"), rs.getInt("released_months"), rs.getString("ap_bill_number"), null);
    }

    /** state: null = everything; otherwise OPEN (not paid or cancelled), OVERDUE, DUE_SOON, UPCOMING, PAID. */
    @Transactional(readOnly = true)
    public List<InstalmentResponse> list(TenantId t, LocalDate from, LocalDate to, String state, UUID policyId) {
        StringBuilder sql = new StringBuilder(SELECT);
        List<Object> args = new ArrayList<>(List.of(t.getValue()));
        if (from != null) { sql.append(" AND i.due_date >= ?"); args.add(from); }
        if (to != null) { sql.append(" AND i.due_date <= ?"); args.add(to); }
        if (policyId != null) { sql.append(" AND i.policy_id = ?"); args.add(policyId); }
        InsAccess.Limit limit = access.limit(t, "p.line_of_business");
        sql.append(limit.sql()); args.addAll(limit.args());
        if ("PAID".equals(state)) sql.append(" AND i.status = 'PAID'");
        else if (state != null && !state.isBlank()) sql.append(" AND i.status = 'DUE'");
        else sql.append(" AND i.status <> 'CANCELLED'");
        sql.append(" ORDER BY i.due_date, p.policy_number LIMIT 1000");
        List<InstalmentResponse> rows = withBillStatus(t, jdbc.query(sql.toString(), (rs, n) -> map(rs), args.toArray()));
        if (state == null || state.isBlank() || "OPEN".equals(state) || "PAID".equals(state)) return rows;
        return rows.stream().filter(r -> state.equals(r.state())).toList();
    }

    /** Fills in each bill's current state from Accounts Payable, in one lookup. */
    private List<InstalmentResponse> withBillStatus(TenantId t, List<InstalmentResponse> rows) {
        List<UUID> withBill = rows.stream().filter(r -> r.apBillNumber() != null).map(InstalmentResponse::id).toList();
        if (withBill.isEmpty()) return rows;
        Map<UUID, UUID> billOf = new HashMap<>();
        jdbc.query("SELECT id, ap_bill_id FROM ins_premium_instalments WHERE tenant_id = ? AND id = ANY (?)", rs -> { UUID b = rs.getObject(2, UUID.class); if (b != null) billOf.put(rs.getObject(1, UUID.class), b); },
                t.getValue(), withBill.toArray(new UUID[0]));
        List<UUID> ids = new ArrayList<>(billOf.values());
        if (ids.isEmpty()) return rows;
        Map<UUID, String> st = payables.billStatuses(t, ids);
        return rows.stream().map(r -> !billOf.containsKey(r.id()) ? r : withStatus(r, PayablesRules.statusLabel(st.get(billOf.get(r.id()))))).toList();
    }

    private static InstalmentResponse withStatus(InstalmentResponse r, String label) {
        return new InstalmentResponse(r.id(), r.policyId(), r.policyNumber(), r.insurerName(), r.lineOfBusiness(), r.dueDate(), r.amount(), r.state(), r.paidOn(), r.paidAmount(),
                r.reference(), r.recordedName(), r.daysOverdue(), r.postingStatus(), r.journalNumber(), r.postingNote(), r.spreadMonths(), r.releasedMonths(), r.apBillNumber(), label);
    }

    @Transactional(readOnly = true)
    public PremiumTotals totals(TenantId t) {
        List<InstalmentResponse> open = list(t, null, null, "OPEN", null);
        LocalDate today = today();
        BigDecimal oa = BigDecimal.ZERO, sa = BigDecimal.ZERO, na = BigDecimal.ZERO;
        long oc = 0, sc = 0, nc = 0;
        for (InstalmentResponse r : open) {
            if ("OVERDUE".equals(r.state())) { oc++; oa = oa.add(r.amount()); }
            else {
                if ("DUE_SOON".equals(r.state())) { sc++; sa = sa.add(r.amount()); }
                if (!r.dueDate().isAfter(today.plusDays(30))) { nc++; na = na.add(r.amount()); }
            }
        }
        return new PremiumTotals(oc, oa, sc, sa, nc, na);
    }

    // ── paying ───────────────────────────────────────────────────────────────

    private record Row(UUID policyId, LocalDate due, String status, String line) {}

    private Row row(TenantId t, UUID id) {
        Row r = jdbc.query("SELECT i.policy_id, i.due_date, i.status, p.line_of_business FROM ins_premium_instalments i JOIN ins_policies p ON p.id = i.policy_id WHERE i.tenant_id = ? AND i.id = ? FOR UPDATE OF i",
                rs -> rs.next() ? new Row(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4)) : null, t.getValue(), id);
        if (r == null) throw new ResourceNotFoundException("InsPremiumInstalment", id.toString());
        access.requireLine(t, r.line());
        access.requirePolicyEntity(t, r.policyId());
        return r;
    }

    @Transactional
    public InstalmentResponse markPaid(TenantId t, UUID id, PayRequest req) {
        Row r = row(t, id);
        if (!"DUE".equals(r.status())) throw new HandyFlowException("This payment is already " + r.status().toLowerCase(), HttpStatus.CONFLICT, "INSURANCE_INSTALMENT_STATE");
        String problem = PremiumRules.paymentProblem(req.paidOn(), req.paidAmount(), today());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INSURANCE_INSTALMENT_INVALID");
        String who = null; UUID whoId = null;
        try { if (TenantContext.hasTenant()) { whoId = TenantContext.getCurrentUserId(); who = TenantContext.getCurrentUserName(); } } catch (RuntimeException ignored) { /* system */ }
        jdbc.update("UPDATE ins_premium_instalments SET status = 'PAID', paid_on = ?, paid_amount = ?, reference = ?, recorded_by = ?, recorded_name = ? WHERE tenant_id = ? AND id = ?",
                req.paidOn(), req.paidAmount(), req.reference() == null || req.reference().isBlank() ? null : req.reference().trim(), whoId, who, t.getValue(), id);
        note(t, r, "PREMIUM_PAID", "Premium due " + r.due() + " paid: R " + req.paidAmount().toPlainString());
        Boolean viaBill = jdbc.queryForObject("SELECT ap_bill_id IS NOT NULL FROM ins_premium_instalments WHERE id = ?", Boolean.class, id);
        if (Boolean.TRUE.equals(viaBill)) note(t, r, "PREMIUM_PAID_VIA_BILL", "Payment due " + r.due() + " is paid through its bill in Accounts Payable, so nothing is posted from here");
        else posting.postIfOn(t, id);   // to Accounts, when switched on; a problem is kept on the payment, never undoes it
        return one(t, id);
    }

    /** Sends a payment that is still due to Accounts Payable as a draft bill. AP's own approval and payment controls take over from there. */
    @Transactional
    public InstalmentResponse sendToPayables(TenantId t, UUID id) {
        Row r = row(t, id);
        var cur = jdbc.queryForMap("SELECT i.amount, i.posting_status, i.ap_bill_id, p.policy_number, p.insurer_name FROM ins_premium_instalments i JOIN ins_policies p ON p.id = i.policy_id WHERE i.id = ?", id);
        String problem = PayablesRules.problem(r.status(), cur.get("ap_bill_id") != null, (String) cur.get("posting_status"));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "INSURANCE_INSTALMENT_STATE");
        String insurer = (String) cur.get("insurer_name");
        if (insurer == null || insurer.isBlank()) throw new HandyFlowException("Add the insurer's name to the policy first", HttpStatus.BAD_REQUEST, "INSURANCE_INSURER_MISSING");
        UUID who = null;
        try { if (TenantContext.hasTenant()) who = TenantContext.getCurrentUserId(); } catch (RuntimeException ignored) { /* system */ }
        String policyNumber = (String) cur.get("policy_number");
        var bill = payables.createBillFromInsurancePremium(t, insurer.trim(), id.toString(), PayablesRules.billNumber(policyNumber, r.due()), today(), r.due(),
                (BigDecimal) cur.get("amount"), PayablesRules.description(policyNumber, insurer, r.due()), who);
        jdbc.update("UPDATE ins_premium_instalments SET ap_bill_id = ?, ap_bill_number = ? WHERE tenant_id = ? AND id = ?", bill.id(), bill.number(), t.getValue(), id);
        note(t, r, "PREMIUM_BILLED", "Payment due " + r.due() + " sent to Accounts Payable as bill " + bill.number());
        return one(t, id);
    }

    /** Undo a payment recorded by mistake. */
    @Transactional
    public InstalmentResponse markUnpaid(TenantId t, UUID id) {
        Row r = row(t, id);
        if (!"PAID".equals(r.status())) throw new HandyFlowException("This payment has not been recorded as paid", HttpStatus.CONFLICT, "INSURANCE_INSTALMENT_STATE");
        InstalmentResponse now = one(t, id);
        posting.requireUnpayable(t, id, now.postingStatus(), now.journalNumber());
        posting.forgetReleases(t, id);
        jdbc.update("UPDATE ins_premium_instalments SET status = 'DUE', paid_on = NULL, paid_amount = NULL, reference = NULL, recorded_by = NULL, recorded_name = NULL, posting_status = NULL, journal_number = NULL, posting_note = NULL WHERE tenant_id = ? AND id = ?", t.getValue(), id);
        note(t, r, "PREMIUM_UNPAID", "Payment due " + r.due() + " put back as unpaid");
        return one(t, id);
    }

    /** Try again to post a payment that is marked paid but is not in Accounts. */
    @Transactional
    public InstalmentResponse postAgain(TenantId t, UUID id) {
        row(t, id);
        posting.retry(t, id);
        return one(t, id);
    }

    private void note(TenantId t, Row r, String type, String text) {
        policies.findActiveById(t, r.policyId()).ifPresent(p -> audit.record(p, type, text, null, null));
    }

    private InstalmentResponse one(TenantId t, UUID id) {
        InstalmentResponse r = jdbc.query(SELECT + " AND i.id = ?", rs -> rs.next() ? map(rs) : null, t.getValue(), id);
        return r == null ? null : withBillStatus(t, List.of(r)).get(0);
    }

    // ── export ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public String csv(TenantId t, LocalDate from, LocalDate to) {
        StringBuilder sb = new StringBuilder("Due date,Policy,Insurer,Cover,Amount,Status,Paid on,Amount paid,Reference\r\n");
        for (InstalmentResponse r : list(t, from, to, null, null)) {
            sb.append(String.join(",", r.dueDate().toString(), PremiumRules.csvCell(r.policyNumber()), PremiumRules.csvCell(r.insurerName()), PremiumRules.csvCell(r.lineOfBusiness()), r.amount().toPlainString(), r.state(),
                    r.paidOn() == null ? "" : r.paidOn().toString(), r.paidAmount() == null ? "" : r.paidAmount().toPlainString(), PremiumRules.csvCell(r.reference()))).append("\r\n");
        }
        return sb.toString();
    }
}
