package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.CommercialRules;
import za.co.handyflow.platform.property.domain.model.RecoveryRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** The building's cost pool, and the year-end reconciliation across all its commercial leases (PR-29). */
@Service
@RequiredArgsConstructor
public class PropertyRecoveryService {

    public record PoolItem(UUID id, String category, BigDecimal amount, boolean recoverable, String note) {}
    public record PoolItemRequest(String category, BigDecimal amount, Boolean recoverable, String note) {}
    public record Pool(int year, List<PoolItem> items, BigDecimal recoverableTotal, BigDecimal notRecoverable) {}
    public record Line(UUID leaseId, String lessee, String unit, BigDecimal sharePercent, BigDecimal shareAmount, BigDecimal billed, BigDecimal trueUp, BigDecimal charge, String outcome, String problem) {}
    public record Run(UUID id, UUID propertyId, int year, String basis, BigDecimal capPercent, BigDecimal poolTotal, String status, List<Line> lines, BigDecimal totalCharge, BigDecimal totalRefundDue, String warning) {}
    public record RunRequest(String basis, BigDecimal capPercent) {}

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;

    // ── Cost pool ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Pool pool(TenantId t, UUID propertyId, int year) {
        property(t, propertyId);
        List<PoolItem> items = jdbc.query("SELECT id, category, amount, recoverable, note FROM property_cost_pool WHERE property_id = ? AND year = ? ORDER BY category",
                (rs, i) -> new PoolItem(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBoolean(4), rs.getString(5)), propertyId, year);
        BigDecimal rec = RecoveryRules.recoverableTotal(items.stream().map(i -> new RecoveryRules.Item(i.amount(), i.recoverable())).toList());
        BigDecimal all = items.stream().map(PoolItem::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Pool(year, items, rec, all.subtract(rec));
    }

    @Transactional
    public Pool savePoolItem(TenantId t, UUID propertyId, int year, PoolItemRequest r, UUID user) {
        property(t, propertyId);
        if (isPosted(propertyId, year)) throw new HandyFlowException("This year is already reconciled and posted, so the costs cannot change.", HttpStatus.CONFLICT, "POSTED");
        if (r.category() == null || r.category().trim().length() < 2) throw bad("Give the cost a name, for example Security.", "CATEGORY");
        if (r.amount() == null || r.amount().signum() < 0) throw bad("The amount cannot be negative.", "AMOUNT");
        jdbc.update("""
                INSERT INTO property_cost_pool (id, tenant_id, property_id, year, category, amount, recoverable, note, created_by) VALUES (?,?,?,?,?,?,?,?,?)
                ON CONFLICT (property_id, year, category) DO UPDATE SET amount = EXCLUDED.amount, recoverable = EXCLUDED.recoverable, note = EXCLUDED.note""",
                UUID.randomUUID(), t.getValue(), propertyId, year, r.category().trim(), r.amount(), r.recoverable() == null || r.recoverable(), blank(r.note()), user);
        return pool(t, propertyId, year);
    }

    @Transactional
    public Pool deletePoolItem(TenantId t, UUID propertyId, int year, UUID id) {
        property(t, propertyId);
        if (isPosted(propertyId, year)) throw new HandyFlowException("This year is already reconciled and posted, so the costs cannot change.", HttpStatus.CONFLICT, "POSTED");
        jdbc.update("DELETE FROM property_cost_pool WHERE id = ? AND property_id = ? AND year = ?", id, propertyId, year);
        return pool(t, propertyId, year);
    }

    // ── Reconciliation ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Run get(TenantId t, UUID propertyId, int year) {
        property(t, propertyId);
        List<Map<String, Object>> r = jdbc.queryForList("SELECT * FROM property_recovery_runs WHERE property_id = ? AND year = ?", propertyId, year);
        return r.isEmpty() ? null : load(r.get(0));
    }

    /** Works out every commercial lease's share, the estimates it was billed and the true-up. Saves it as a draft. Can be done again until it is posted. */
    @Transactional
    public Run calculate(TenantId t, UUID propertyId, int year, RunRequest req, UUID user) {
        property(t, propertyId);
        String basis = req.basis() == null ? "" : req.basis().toUpperCase();
        if (!basis.equals("AREA") && !basis.equals("LEASE_PERCENT")) throw bad("Choose how shares are worked out: floor area or the percentage in each lease.", "BASIS");
        if (req.capPercent() != null && req.capPercent().signum() < 0) throw bad("The cap cannot be negative.", "CAP");
        if (isPosted(propertyId, year)) throw new HandyFlowException("This year is already reconciled and posted.", HttpStatus.CONFLICT, "POSTED");
        Pool pool = pool(t, propertyId, year);
        if (pool.recoverableTotal().signum() <= 0) throw bad("Enter the building's recoverable costs for the year first.", "NO_POOL");

        BigDecimal totalArea = jdbc.queryForObject("SELECT COALESCE(SUM(size_sqm), 0) FROM property_units WHERE property_id = ? AND unit_type = 'COMMERCIAL' AND deleted_at IS NULL", BigDecimal.class, propertyId);
        List<Map<String, Object>> leases = jdbc.queryForList("""
                SELECT l.id, l.lessee_name, (p.name || ' / ' || u.unit_number) AS unit, u.size_sqm, l.opex_share_pct
                  FROM leases l JOIN property_units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                 WHERE l.tenant_id = ? AND u.property_id = ? AND l.deleted_at IS NULL AND l.lease_type = 'COMMERCIAL'
                   AND l.status IN ('ACTIVE','TERMINATED','EXPIRED')
                   AND l.start_date <= ? AND (l.end_date IS NULL OR l.end_date >= ?)
                 ORDER BY u.unit_number""", t.getValue(), propertyId, java.sql.Date.valueOf(LocalDate.of(year, 12, 31)), java.sql.Date.valueOf(LocalDate.of(year, 1, 1)));

        UUID runId = jdbc.queryForList("SELECT id FROM property_recovery_runs WHERE property_id = ? AND year = ?", UUID.class, propertyId, year).stream().findFirst().orElse(null);
        if (runId == null) {
            runId = UUID.randomUUID();
            jdbc.update("INSERT INTO property_recovery_runs (id, tenant_id, property_id, year, basis, cap_percent, pool_total, created_by) VALUES (?,?,?,?,?,?,?,?)",
                    runId, t.getValue(), propertyId, year, basis, req.capPercent(), pool.recoverableTotal(), user);
        } else {
            jdbc.update("UPDATE property_recovery_runs SET basis = ?, cap_percent = ?, pool_total = ?, created_by = ?, created_at = now() WHERE id = ?", basis, req.capPercent(), pool.recoverableTotal(), user, runId);
            jdbc.update("DELETE FROM property_recovery_lines WHERE run_id = ?", runId);
        }
        for (Map<String, Object> l : leases) {
            UUID leaseId = (UUID) l.get("id");
            BigDecimal share = RecoveryRules.sharePercent(basis, (BigDecimal) l.get("opex_share_pct"), (BigDecimal) l.get("size_sqm"), totalArea);
            if (share == null) {
                jdbc.update("INSERT INTO property_recovery_lines (id, tenant_id, run_id, lease_id, lessee, unit, share_percent, share_amount, billed, true_up, charge, outcome, problem) VALUES (?,?,?,?,?,?,0,0,0,0,0,'SKIPPED',?)",
                        UUID.randomUUID(), t.getValue(), runId, leaseId, l.get("lessee_name"), l.get("unit"),
                        basis.equals("AREA") ? "No floor area on the unit." : "No operating cost percentage on the lease.");
                continue;
            }
            BigDecimal amount = RecoveryRules.shareAmount(pool.recoverableTotal(), share);
            BigDecimal billed = billed(leaseId, year);
            BigDecimal up = CommercialRules.opexTrueUp(pool.recoverableTotal(), share, billed);
            BigDecimal charge = RecoveryRules.charge(up, billed, req.capPercent());
            String problem = alreadyReconciled(leaseId, year) ? "Already reconciled by hand on the lease." : null;
            jdbc.update("INSERT INTO property_recovery_lines (id, tenant_id, run_id, lease_id, lessee, unit, share_percent, share_amount, billed, true_up, charge, outcome, problem) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), t.getValue(), runId, leaseId, l.get("lessee_name"), l.get("unit"), share, amount, billed, up, charge,
                    problem != null ? "SKIPPED" : RecoveryRules.outcome(up, charge), problem);
        }
        return get(t, propertyId, year);
    }

    /** Posts the charges of a draft run. Each lease is charged once (the line is claimed before the charge is made). Refunds are never posted: a person refunds or credits them. */
    @Transactional
    public Run post(TenantId t, UUID propertyId, int year, UUID user) {
        property(t, propertyId);
        List<Map<String, Object>> r = jdbc.queryForList("SELECT * FROM property_recovery_runs WHERE property_id = ? AND year = ? FOR UPDATE", propertyId, year);
        if (r.isEmpty()) throw bad("Work out the reconciliation first.", "NO_RUN");
        if ("POSTED".equals(r.get(0).get("status"))) throw new HandyFlowException("This year is already posted.", HttpStatus.CONFLICT, "POSTED");
        Run run = load(r.get(0));
        String shares = RecoveryRules.sharesProblem(run.lines().stream().filter(l -> !"SKIPPED".equals(l.outcome())).map(Line::sharePercent).toList());
        if (shares != null) throw bad(shares, "SHARES");
        for (Line l : run.lines()) {
            if (!"CHARGE".equals(l.outcome())) continue;
            int claimed = jdbc.update("UPDATE property_recovery_lines SET outcome = 'POSTED' WHERE run_id = ? AND lease_id = ? AND outcome = 'CHARGE'", run.id(), l.leaseId());
            if (claimed == 0) continue;
            ledger.postCharge(t, ledger.lease(t, l.leaseId()), "OPEX", "Operating cost reconciliation " + year, year, 12, LocalDate.now(), l.charge(), null, null, user, null);
        }
        jdbc.update("UPDATE property_recovery_runs SET status = 'POSTED', posted_by = ?, posted_at = now() WHERE id = ?", user, run.id());
        return get(t, propertyId, year);
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private Run load(Map<String, Object> r) {
        UUID id = (UUID) r.get("id");
        List<Line> lines = jdbc.query("SELECT lease_id, lessee, unit, share_percent, share_amount, billed, true_up, charge, outcome, problem FROM property_recovery_lines WHERE run_id = ? ORDER BY unit",
                (rs, i) -> new Line(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getString(9), rs.getString(10)), id);
        BigDecimal charge = lines.stream().filter(l -> Set.of("CHARGE", "POSTED").contains(l.outcome())).map(Line::charge).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal refund = lines.stream().filter(l -> "REFUND_DUE".equals(l.outcome())).map(l -> l.trueUp().negate()).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BigDecimal> sh = lines.stream().filter(l -> !"SKIPPED".equals(l.outcome())).map(Line::sharePercent).toList();
        return new Run(id, (UUID) r.get("property_id"), (Integer) r.get("year"), (String) r.get("basis"), (BigDecimal) r.get("cap_percent"), (BigDecimal) r.get("pool_total"), (String) r.get("status"),
                lines, charge, refund, RecoveryRules.sharesProblem(sh));
    }

    private BigDecimal billed(UUID leaseId, int year) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(amount_excl), 0) FROM lease_transactions WHERE lease_id = ? AND tx_type = 'CHARGE' AND charge_type = 'OPEX' AND reversed = FALSE AND period_year = ? AND description NOT LIKE 'Operating cost reconciliation%'", BigDecimal.class, leaseId, year);
    }

    private boolean alreadyReconciled(UUID leaseId, int year) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM lease_transactions WHERE lease_id = ? AND tx_type = 'CHARGE' AND charge_type = 'OPEX' AND reversed = FALSE AND period_year = ? AND period_month = 12 AND description LIKE 'Operating cost reconciliation%'", Integer.class, leaseId, year);
        return n != null && n > 0;
    }

    private boolean isPosted(UUID propertyId, int year) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM property_recovery_runs WHERE property_id = ? AND year = ? AND status = 'POSTED'", Integer.class, propertyId, year);
        return n != null && n > 0;
    }

    private void property(TenantId t, UUID id) {
        if (jdbc.queryForObject("SELECT count(*) FROM properties WHERE id = ? AND tenant_id = ?", Integer.class, id, t.getValue()) == 0) throw new ResourceNotFoundException("Property", String.valueOf(id));
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
}
