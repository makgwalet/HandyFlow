package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.property.application.internal.LedgerService.LeaseRow;
import za.co.handyflow.platform.property.domain.model.RentEngine;
import za.co.handyflow.platform.property.dto.LedgerDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.InvoiceVat;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The monthly billing run (R-BIL-01..08). Preview shows every line that would be raised; posting raises them, one lease at a time in
 * its own transaction, so one lease failing never stops the others. Running it again only raises what is missing.
 */
@Slf4j
@Service("propertyBillingRunService")
@RequiredArgsConstructor
public class BillingRunService {

    private final LedgerService ledger;
    private final JdbcTemplate jdbc;
    private final InvoiceVat companyVat;
    private final PlatformTransactionManager txManager;

    private record Planned(String chargeType, String description, BigDecimal excl, String vatOverride, LocalDate due, String note) {}

    public BillingPreview preview(TenantId tenantId, int year, int month) {
        check(year, month);
        List<BillingLine> lines = new ArrayList<>();
        int fresh = 0, skipped = 0;
        BigDecimal rate = companyVat.tickedRate(tenantId, LocalDate.now(), true);
        BigDecimal te = BigDecimal.ZERO, tv = BigDecimal.ZERO, tg = BigDecimal.ZERO;
        for (LeaseRow lease : ledger.billableLeases(tenantId, year, month)) {
            for (Planned p : plan(lease, year, month, false)) {
                boolean exists = exists(lease.id(), p, year, month);
                boolean standard = "STANDARD".equals(p.vatOverride() != null ? p.vatOverride() : lease.vat());
                BigDecimal vat = RentEngine.vat(p.excl(), rate, standard);
                BigDecimal gross = p.excl().add(vat);
                lines.add(new BillingLine(lease.id(), lease.lessee(), lease.unitLabel(), p.chargeType(), p.description(), p.excl(), vat, gross,
                        p.due(), exists ? "SKIPPED" : "NEW", exists ? "Already charged" : p.note()));
                if (exists) skipped++; else { fresh++; te = te.add(p.excl()); tv = tv.add(vat); tg = tg.add(gross); }
            }
        }
        return new BillingPreview(year, month, lines, fresh, skipped, te, tv, tg);
    }

    public BillingRunResponse post(TenantId tenantId, int year, int month, UUID userId) {
        check(year, month);
        UUID runId = UUID.randomUUID();
        jdbc.update("INSERT INTO billing_runs (id, tenant_id, period_year, period_month, status, created_by) VALUES (?, ?, ?, ?, 'COMPLETE', ?)",
                runId, tenantId.getValue(), year, month, userId);
        TransactionTemplate tx = new TransactionTemplate(txManager);
        List<LeaseRow> leases = ledger.billableLeases(tenantId, year, month);
        int made = 0, skipped = 0;
        BigDecimal total = BigDecimal.ZERO;
        List<String> failures = new ArrayList<>();
        for (LeaseRow lease : leases) {
            try {
                BigDecimal[] sum = {BigDecimal.ZERO};
                int[] counts = {0, 0};
                tx.executeWithoutResult(status -> {
                    ledger.applyEscalations(lease, LocalDate.of(year, month, 1));
                    LeaseRow fresh = ledger.lease(tenantId, lease.id());       // the rent may just have changed
                    for (Planned p : plan(fresh, year, month, true)) {
                        UUID id = ledger.postCharge(tenantId, fresh, p.chargeType(), p.description(), year, month, p.due(), p.excl(),
                                p.vatOverride(), runId, userId, null);
                        if (id == null) counts[1]++; else { counts[0]++; sum[0] = sum[0].add(p.excl()); }
                    }
                });
                made += counts[0];
                skipped += counts[1];
                total = total.add(sum[0]);
            } catch (Exception e) {
                log.error("[Property] Billing run {}: lease {} failed: {}", runId, lease.id(), e.getMessage(), e);
                failures.add(lease.unitLabel() + " · " + lease.lessee() + ": " + e.getMessage());
            }
        }
        jdbc.update("""
                UPDATE billing_runs SET status = ?, leases_seen = ?, charges_made = ?, skipped = ?, failed = ?, total_amount = ?, failures = ?, finished_at = now()
                 WHERE id = ?
                """, failures.isEmpty() ? "COMPLETE" : "PARTIAL", leases.size(), made, skipped, failures.size(), total,
                failures.isEmpty() ? null : String.join("\n", failures), runId);
        return new BillingRunResponse(runId, year, month, failures.isEmpty() ? "COMPLETE" : "PARTIAL", leases.size(), made, skipped,
                failures.size(), total, failures);
    }

    public List<BillingRunResponse> history(TenantId tenantId) {
        return jdbc.query("""
                SELECT id, period_year, period_month, status, leases_seen, charges_made, skipped, failed, total_amount, failures
                  FROM billing_runs WHERE tenant_id = ? ORDER BY started_at DESC LIMIT 60
                """, (rs, i) -> new BillingRunResponse(rs.getObject(1, UUID.class), rs.getInt(2), rs.getInt(3), rs.getString(4), rs.getInt(5),
                rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getBigDecimal(9),
                rs.getString(10) == null ? List.of() : List.of(rs.getString(10).split("\n"))), tenantId.getValue());
    }

    /** True when a tenant has switched automatic billing on and this month has not been billed yet. */
    public boolean autoBillingDue(TenantId tenantId, LocalDate today) {
        if (!ledger.settings(tenantId).autoBilling()) return false;
        Integer done = jdbc.queryForObject("SELECT count(*) FROM billing_runs WHERE tenant_id = ? AND period_year = ? AND period_month = ? AND status = 'COMPLETE'",
                Integer.class, tenantId.getValue(), today.getYear(), today.getMonthValue());
        return done == null || done == 0;
    }

    // ── Planning ────────────────────────────────────────────────────────────

    /** The lines for one lease and month. When {@code persisted} is false, escalations that are due are worked out here without saving them. */
    private List<Planned> plan(LeaseRow lease, int year, int month, boolean persisted) {
        List<Planned> out = new ArrayList<>();
        LocalDate periodStart = LocalDate.of(year, month, 1);
        List<RentEngine.Term> terms = new ArrayList<>(ledger.terms(lease.id()));
        if (terms.isEmpty()) terms.add(new RentEngine.Term(lease.start(), lease.rent()));
        String note = null;
        if (!persisted) {
            List<RentEngine.Escalation> due = ledger.escalationsFor(lease, terms, periodStart);
            for (RentEngine.Escalation e : due) terms.add(new RentEngine.Term(e.effectiveFrom(), e.newRent()));
            if (!due.isEmpty()) note = "Escalation to R" + due.get(due.size() - 1).newRent().toPlainString() + " from " + due.get(due.size() - 1).effectiveFrom();
        }
        BigDecimal rent = RentEngine.rentFor(terms, periodStart, terms.get(0).rent());
        BigDecimal rentAmount = RentEngine.proRata(rent, year, month, lease.start(), lease.end());
        if (rentAmount.signum() > 0) {
            LocalDate due = RentEngine.dueDate(year, month, lease.paymentDay());
            if (lease.start().isAfter(due) && YearMonth.from(lease.start()).equals(YearMonth.of(year, month))) due = lease.start();
            boolean partial = rentAmount.compareTo(RentEngine.money(rent)) != 0;
            out.add(new Planned("RENT", "Rent " + year + "-" + String.format("%02d", month), rentAmount, null, due,
                    note != null ? note : (partial ? "Part month" : null)));
        }
        for (Object[] r : recurringFor(lease.id(), periodStart)) {
            out.add(new Planned((String) r[0], (String) r[1], (BigDecimal) r[2], (String) r[3],
                    RentEngine.dueDate(year, month, lease.paymentDay()), null));
        }
        return out;
    }

    private List<Object[]> recurringFor(UUID leaseId, LocalDate periodStart) {
        LocalDate periodEnd = YearMonth.from(periodStart).atEndOfMonth();
        return jdbc.query("""
                SELECT charge_type, description, amount, vat_treatment FROM lease_recurring_charges
                 WHERE lease_id = ? AND active = TRUE AND start_date <= ? AND (end_date IS NULL OR end_date >= ?) ORDER BY created_at
                """, (rs, i) -> new Object[]{rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getString(4)},
                leaseId, Date.valueOf(periodEnd), Date.valueOf(periodStart));
    }

    private boolean exists(UUID leaseId, Planned p, int year, int month) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM lease_transactions WHERE lease_id = ? AND tx_type = 'CHARGE' AND reversed = FALSE AND charge_type = ?
                   AND description = ? AND period_year = ? AND period_month = ?
                """, Integer.class, leaseId, p.chargeType(), p.description(), year, month);
        return n != null && n > 0;
    }

    private static void check(int year, int month) {
        if (month < 1 || month > 12 || year < 2000 || year > 2100)
            throw new HandyFlowException("That is not a valid billing month.", HttpStatus.BAD_REQUEST, "PERIOD");
    }
}
