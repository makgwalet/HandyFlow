package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.application.internal.LedgerService.JLine;
import za.co.handyflow.platform.property.application.internal.LedgerService.LeaseRow;
import za.co.handyflow.platform.property.domain.model.DepositEngine;
import za.co.handyflow.platform.property.domain.model.RentEngine;
import za.co.handyflow.platform.property.dto.DepositDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The deposit register (Rental Housing Act s5; R-DEP-01..09). The deposit is the tenant's money held by the landlord: it is a liability,
 * interest belongs to the tenant, deductions need a reason and evidence, and the refund has a deadline. Money in is a receipt matched to the
 * lease's DEPOSIT charge; interest is worked out from those receipts and the rate history whenever it is asked for.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DepositService {

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final PropertyScopeService scope;

    // ── Rates ───────────────────────────────────────────────────────────────

    public List<RateResponse> rates(TenantId tenantId) {
        return jdbc.query("SELECT effective_from, annual_percent, note FROM deposit_rates WHERE tenant_id = ? ORDER BY effective_from",
                (rs, i) -> new RateResponse(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2), rs.getString(3)), tenantId.getValue());
    }

    @Transactional
    public RateResponse addRate(TenantId tenantId, RateRequest r) {
        jdbc.update("""
                INSERT INTO deposit_rates (tenant_id, effective_from, annual_percent, note) VALUES (?, ?, ?, ?)
                ON CONFLICT (tenant_id, effective_from) DO UPDATE SET annual_percent = EXCLUDED.annual_percent, note = EXCLUDED.note
                """, tenantId.getValue(), Date.valueOf(r.effectiveFrom()), r.annualPercent(), r.note());
        return new RateResponse(r.effectiveFrom(), r.annualPercent(), r.note());
    }

    private List<DepositEngine.Rate> engineRates(TenantId tenantId) {
        return rates(tenantId).stream().map(x -> new DepositEngine.Rate(x.effectiveFrom(), x.annualPercent())).toList();
    }

    // ── Statement and register ──────────────────────────────────────────────

    /** The deposit as it stands (or as it was settled), with interest worked out to {@code asOf}. */
    public DepositStatement statement(TenantId tenantId, UUID leaseId, LocalDate asOf) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        BigDecimal required = jdbc.queryForObject("SELECT deposit_amount FROM leases WHERE id = ?", BigDecimal.class, leaseId);
        List<String> warnings = new ArrayList<>();
        SettlementInfo settlement = settlementOf(leaseId);

        List<DepositEngine.Flow> flows = flows(leaseId);
        BigDecimal held = flows.stream().map(DepositEngine.Flow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDate to = settlement != null ? settlement.settledOn() : asOf;
        List<DepositEngine.Rate> rates = engineRates(tenantId);
        if (rates.isEmpty() && held.signum() > 0) warnings.add("No deposit interest rate is set, so no interest is being added. Add the rate your bank pays on the deposit account.");
        if (designatedAccount(tenantId) == null && held.signum() > 0) warnings.add("No designated deposit bank account is set. The deposit must be held in an interest-bearing account.");
        List<DepositEngine.Month> months = DepositEngine.interest(flows, rates, to);
        BigDecimal interest = settlement != null ? settlement.interest() : DepositEngine.totalInterest(months);

        List<DeductionResponse> items = deductions(leaseId);
        BigDecimal deductions = items.stream().map(DeductionResponse::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        DepositEngine.Settlement preview = DepositEngine.settle(held, interest, deductions);

        LocalDate end = lease.end();
        boolean ended = end != null && !end.isAfter(LocalDate.now()) || !"ACTIVE".equals(lease.status());
        LocalDate deadline = settlement != null ? settlement.refundDue() : (ended && end != null && held.signum() > 0
                ? DepositEngine.refundDeadline(end, !items.isEmpty(), null, true) : null);
        boolean overdue = settlement == null && deadline != null && LocalDate.now().isAfter(deadline);
        if (overdue) warnings.add("The refund was due on " + deadline + ". Settle the deposit now.");

        String status = settlement != null ? "SETTLED" : held.signum() <= 0 ? "NOT_PAID" : held.compareTo(required) < 0 ? "PART_PAID" : "HELD";
        List<InterestMonth> rows = months.stream().map(m -> new InterestMonth(m.month().format(DateTimeFormatter.ofPattern("MMM yyyy")),
                m.ratePercent(), m.interest(), m.closing())).toList();
        return new DepositStatement(leaseId, lease.lessee(), lease.unitLabel(), required, RentEngine.money(held), interest, deductions,
                preview.refund(), status, end, deadline, overdue, items, rows, settlement, warnings);
    }

    public List<RegisterRow> register(TenantId tenantId) {
        PropertyScopeService.Limit lim = scope.byLease(tenantId, "id");
        List<Object> args = new ArrayList<>(List.of(tenantId.getValue()));
        args.addAll(lim.args());
        List<UUID> ids = jdbc.queryForList("SELECT id FROM leases WHERE tenant_id = ? AND deleted_at IS NULL AND deposit_amount > 0" + lim.sql() + " ORDER BY created_at DESC",
                UUID.class, args.toArray());
        List<RegisterRow> out = new ArrayList<>();
        for (UUID id : ids) {
            DepositStatement s = statement(tenantId, id, LocalDate.now());
            out.add(new RegisterRow(id, s.lessee(), s.unit(), s.required(), s.held(), s.interest(), s.status(), s.leaseEnd(), s.refundDeadline(), s.refundOverdue()));
        }
        // refunds overdue first, then those with a deadline soonest, then the rest
        out.sort((a, b) -> {
            if (a.refundOverdue() != b.refundOverdue()) return a.refundOverdue() ? -1 : 1;
            if (a.refundDeadline() == null || b.refundDeadline() == null) return a.refundDeadline() == null ? (b.refundDeadline() == null ? 0 : 1) : -1;
            return a.refundDeadline().compareTo(b.refundDeadline());
        });
        return out;
    }

    // ── Deductions ──────────────────────────────────────────────────────────

    @Transactional
    public DeductionResponse addDeduction(TenantId tenantId, UUID leaseId, DeductionRequest r, UUID userId) {
        ledger.lease(tenantId, leaseId);
        if (settlementOf(leaseId) != null) throw bad("This deposit has been settled.", "DEPOSIT_SETTLED");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO deposit_deductions (id, tenant_id, lease_id, item, reason, evidence, amount, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), leaseId, r.item().trim(), r.reason().trim(), r.evidence().trim(), RentEngine.money(r.amount()), userId);
        return new DeductionResponse(id, r.item().trim(), r.reason().trim(), r.evidence().trim(), RentEngine.money(r.amount()));
    }

    @Transactional
    public void removeDeduction(TenantId tenantId, UUID leaseId, UUID id) {
        if (settlementOf(leaseId) != null) throw bad("This deposit has been settled.", "DEPOSIT_SETTLED");
        int n = jdbc.update("DELETE FROM deposit_deductions WHERE id = ? AND lease_id = ? AND tenant_id = ?", id, leaseId, tenantId.getValue());
        if (n == 0) throw new ResourceNotFoundException("Deduction", id.toString());
    }

    // ── Settlement ──────────────────────────────────────────────────────────

    /**
     * Ends the deposit: adds the tenant's interest, applies the evidenced deductions, refunds the rest. Deductions above what is held are
     * capped and the remainder is raised as a charge on the lease ledger for the tenant to pay (R-DEP-09).
     */
    @Transactional
    public DepositStatement settle(TenantId tenantId, UUID leaseId, SettleRequest r, UUID userId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        if (settlementOf(leaseId) != null) throw bad("This deposit has already been settled.", "DEPOSIT_SETTLED");
        LocalDate today = LocalDate.now();
        if ("ACTIVE".equals(lease.status()) && (lease.end() == null || lease.end().isAfter(today)))
            throw bad("The lease has not ended. End the lease before settling the deposit.", "LEASE_NOT_ENDED");
        LocalDate end = lease.end() != null ? lease.end() : today;
        if (r.restoredOn() != null && r.restoredOn().isAfter(today)) throw bad("The restoration date cannot be in the future.", "DATE");

        List<DepositEngine.Flow> flows = flows(leaseId);
        BigDecimal held = flows.stream().map(DepositEngine.Flow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (held.signum() <= 0) throw bad("No deposit has been received on this lease.", "NO_DEPOSIT");
        List<DeductionResponse> items = deductions(leaseId);
        BigDecimal wanted = items.stream().map(DeductionResponse::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal interest = DepositEngine.totalInterest(DepositEngine.interest(flows, engineRates(tenantId), today));
        DepositEngine.Settlement s = DepositEngine.settle(held, interest, wanted);
        UUID bank = s.refund().signum() > 0 ? ledger.bankFor(tenantId, r.bankAccountId()) : null;
        LocalDate due = DepositEngine.refundDeadline(end, !items.isEmpty(), r.restoredOn(), r.outgoingInspectionAttended());

        UUID sid = UUID.randomUUID();
        String who = lease.lessee();
        SettingsLite st = settingsLite(tenantId);
        if (interest.signum() > 0)
            ledger.postManual(tenantId, "deposit-interest", sid, today, "Deposit interest owed to " + who, List.of(
                    new JLine(st.interestCode(), null, interest, null, "Interest on deposit"),
                    new JLine(st.depositCode(), null, null, interest, "Interest on deposit " + who)));
        if (s.applied().signum() > 0)
            ledger.postManual(tenantId, "deposit-applied", sid, today, "Deposit applied to costs: " + who, List.of(
                    new JLine(st.depositCode(), null, s.applied(), null, "Deposit applied " + who),
                    new JLine(st.incomeCode(), null, null, s.applied(), "Costs recovered from deposit")));
        if (s.shortfall().signum() > 0)
            ledger.postCharge(tenantId, lease, "OTHER", "Costs above the deposit", null, null, today, s.shortfall(), "EXEMPT", null, userId, null);
        if (s.refund().signum() > 0)
            ledger.postManual(tenantId, "deposit-refund", sid, today, "Deposit refund to " + who, List.of(
                    new JLine(st.depositCode(), null, s.refund(), null, "Deposit refunded " + who),
                    new JLine(null, bank, null, s.refund(), "Deposit refunded " + who)));

        jdbc.update("""
                INSERT INTO deposit_settlements (lease_id, tenant_id, settled_on, outgoing_attended, restored_on, refund_due, held, interest, deductions,
                                                 applied, shortfall, refunded, bank_account_id, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, leaseId, tenantId.getValue(), Date.valueOf(today), r.outgoingInspectionAttended(),
                r.restoredOn() == null ? null : Date.valueOf(r.restoredOn()), Date.valueOf(due), RentEngine.money(held), interest, wanted,
                s.applied(), s.shortfall(), s.refund(), bank, userId);
        log.info("[Property] Deposit settled lease={} held={} interest={} applied={} refund={}", leaseId, held, interest, s.applied(), s.refund());
        return statement(tenantId, leaseId, today);
    }

    // ── Reading ─────────────────────────────────────────────────────────────

    private List<DepositEngine.Flow> flows(UUID leaseId) {
        return jdbc.query("""
                SELECT r.tx_date, a.amount FROM lease_allocations a
                  JOIN lease_transactions c ON c.id = a.charge_id AND c.charge_type = 'DEPOSIT' AND c.tx_type = 'CHARGE' AND c.reversed = FALSE
                  JOIN lease_transactions r ON r.id = a.receipt_id AND r.tx_type = 'RECEIPT'
                 WHERE a.lease_id = ? AND a.reversed = FALSE ORDER BY r.tx_date
                """, (rs, i) -> new DepositEngine.Flow(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2)), leaseId);
    }

    private List<DeductionResponse> deductions(UUID leaseId) {
        return jdbc.query("SELECT id, item, reason, evidence, amount FROM deposit_deductions WHERE lease_id = ? ORDER BY created_at",
                (rs, i) -> new DeductionResponse(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5)), leaseId);
    }

    private SettlementInfo settlementOf(UUID leaseId) {
        List<SettlementInfo> l = jdbc.query("SELECT settled_on, held, interest, deductions, applied, shortfall, refunded, refund_due FROM deposit_settlements WHERE lease_id = ?",
                (rs, i) -> new SettlementInfo(rs.getDate(1).toLocalDate(), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5),
                        rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getDate(8).toLocalDate()), leaseId);
        return l.isEmpty() ? null : l.get(0);
    }

    private UUID designatedAccount(TenantId tenantId) {
        List<UUID> l = jdbc.query("SELECT deposit_bank_account_id FROM property_settings WHERE tenant_id = ?", (rs, i) -> rs.getObject(1, UUID.class), tenantId.getValue());
        return l.isEmpty() ? null : l.get(0);
    }

    private record SettingsLite(String depositCode, String interestCode, String incomeCode) {}

    private SettingsLite settingsLite(TenantId tenantId) {
        var s = ledger.settings(tenantId);
        return new SettingsLite(s.depositAccountCode(), s.depositInterestCode(), s.otherIncomeCode());
    }

    private static HandyFlowException bad(String msg, String code) { return new HandyFlowException(msg, HttpStatus.BAD_REQUEST, code); }
}
