package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.EscalationRules;
import za.co.handyflow.platform.property.domain.model.RentEngine;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Fixed, stepped and CPI escalation plans for a lease, and the CPI figures (PR-24). The calculation itself lives in LedgerService and RentEngine. */
@Service
@RequiredArgsConstructor
public class PropertyEscalationService {

    public record Step(int anniversary, BigDecimal percent) {}
    public record Plan(String kind, BigDecimal fixedRate, BigDecimal cpiMargin, BigDecimal cpiCap, List<Step> steps, List<Upcoming> upcoming) {}
    public record Upcoming(LocalDate effectiveFrom, BigDecimal newRent) {}
    public record PlanRequest(String kind, BigDecimal cpiMargin, BigDecimal cpiCap, List<Step> steps) {}
    public record CpiRow(int year, BigDecimal percent, String note) {}

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;

    @Transactional(readOnly = true)
    public Plan plan(TenantId t, UUID leaseId) {
        LedgerService.LeaseRow lease = ledger.lease(t, leaseId);
        Map<String, Object> k = jdbc.queryForMap("SELECT escalation_kind, cpi_margin, cpi_cap FROM leases WHERE id = ? AND tenant_id = ?", leaseId, t.getValue());
        List<Step> steps = jdbc.query("SELECT anniversary_no, percent FROM lease_escalation_steps WHERE lease_id = ? AND tenant_id = ? ORDER BY anniversary_no",
                (rs, i) -> new Step(rs.getInt(1), rs.getBigDecimal(2)), leaseId, t.getValue());
        List<RentEngine.Term> terms = new ArrayList<>(ledger.terms(leaseId));
        if (terms.isEmpty()) terms.add(new RentEngine.Term(lease.start(), lease.rent()));
        List<Upcoming> up = ledger.escalationsFor(lease, terms, LocalDate.now().plusYears(3)).stream().map(e -> new Upcoming(e.effectiveFrom(), e.newRent())).toList();
        return new Plan(String.valueOf(k.get("escalation_kind")), lease.escalationRate(), (BigDecimal) k.get("cpi_margin"), (BigDecimal) k.get("cpi_cap"), steps, up);
    }

    @Transactional
    public Plan save(TenantId t, UUID leaseId, PlanRequest r) {
        ledger.lease(t, leaseId);
        String kind = r.kind() == null ? null : r.kind().toUpperCase();
        Map<Integer, BigDecimal> map = new TreeMap<>();
        if (r.steps() != null) for (Step s : r.steps()) {
            if (map.put(s.anniversary(), s.percent()) != null) throw new HandyFlowException("Anniversary " + s.anniversary() + " is listed twice.", HttpStatus.BAD_REQUEST, "ESC_PLAN");
        }
        String problem = EscalationRules.problem(kind, map, r.cpiCap(), r.cpiMargin());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "ESC_PLAN");
        jdbc.update("UPDATE leases SET escalation_kind = ?, cpi_margin = ?, cpi_cap = ?, version = version + 1, updated_at = now() WHERE id = ? AND tenant_id = ?",
                kind, r.cpiMargin() == null ? BigDecimal.ZERO : r.cpiMargin(), "CPI".equals(kind) ? r.cpiCap() : null, leaseId, t.getValue());
        jdbc.update("DELETE FROM lease_escalation_steps WHERE lease_id = ? AND tenant_id = ?", leaseId, t.getValue());
        if ("STEPPED".equals(kind)) map.forEach((n, pct) -> jdbc.update("INSERT INTO lease_escalation_steps (lease_id, tenant_id, anniversary_no, percent) VALUES (?, ?, ?, ?)", leaseId, t.getValue(), n, pct));
        return plan(t, leaseId);
    }

    @Transactional(readOnly = true)
    public List<CpiRow> cpi(TenantId t) {
        return jdbc.query("SELECT effective_year, percent, note FROM property_cpi_rates WHERE tenant_id = ? ORDER BY effective_year DESC",
                (rs, i) -> new CpiRow(rs.getInt(1), rs.getBigDecimal(2), rs.getString(3)), t.getValue());
    }

    @Transactional
    public List<CpiRow> saveCpi(TenantId t, CpiRow r, UUID user) {
        if (r.year() < 2000 || r.year() > 2200) throw new HandyFlowException("Enter a year between 2000 and 2200.", HttpStatus.BAD_REQUEST, "CPI");
        if (r.percent() == null || r.percent().signum() < 0 || r.percent().compareTo(BigDecimal.valueOf(100)) > 0) throw new HandyFlowException("Enter a percent between 0 and 100.", HttpStatus.BAD_REQUEST, "CPI");
        jdbc.update("""
                INSERT INTO property_cpi_rates (tenant_id, effective_year, percent, note, updated_by) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, effective_year) DO UPDATE SET percent = EXCLUDED.percent, note = EXCLUDED.note, updated_at = now(), updated_by = EXCLUDED.updated_by
                """, t.getValue(), r.year(), r.percent(), r.note() == null || r.note().isBlank() ? null : r.note().trim(), user);
        return cpi(t);
    }
}
