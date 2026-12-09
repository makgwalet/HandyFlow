package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyMandateRules.Mandate;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Stores a client's current mandate and checks placements and payment plans against it. */
@Service
@RequiredArgsConstructor
public class CollAgencyMandateService {

    private final JdbcTemplate jdbc;

    public record MandateView(UUID id, UUID clientId, Mandate mandate, String status) {}

    private static final String COLS = "id, client_id, start_date, end_date, scope_note, min_settlement_pct, max_plan_months, enforced, document_reference";

    private MandateView map(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Date end = rs.getDate(4);
        Mandate m = new Mandate(rs.getDate(3).toLocalDate(), end == null ? null : end.toLocalDate(), rs.getString(5),
                rs.getBigDecimal(6), (Integer) rs.getObject(7), rs.getBoolean(8), rs.getString(9));
        return new MandateView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), m, CollAgencyMandateRules.status(m, LocalDate.now()));
    }

    @Transactional(readOnly = true)
    public MandateView current(TenantId tenantId, UUID clientId) {
        List<MandateView> rows = jdbc.query("SELECT " + COLS + " FROM collagency_mandates WHERE tenant_id = ? AND client_id = ? AND ended_at IS NULL",
                (rs, i) -> map(rs), tenantId.getValue(), clientId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** Replaces the client's current mandate: the old one is ended, not edited, so the history stays. */
    @Transactional
    public MandateView replace(TenantId tenantId, UUID clientId, Mandate m, UUID userId) {
        String problem = CollAgencyMandateRules.mandateProblem(m);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_MANDATE");
        jdbc.update("UPDATE collagency_mandates SET ended_at = now() WHERE tenant_id = ? AND client_id = ? AND ended_at IS NULL", tenantId.getValue(), clientId);
        jdbc.update("INSERT INTO collagency_mandates (id, tenant_id, client_id, start_date, end_date, scope_note, min_settlement_pct, max_plan_months, enforced, document_reference, created_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), tenantId.getValue(), clientId, java.sql.Date.valueOf(m.startDate()),
                m.endDate() == null ? null : java.sql.Date.valueOf(m.endDate()), m.scopeNote(), m.minSettlementPct(), m.maxPlanMonths(),
                m.enforced(), m.documentReference(), userId);
        return current(tenantId, clientId);
    }

    @Transactional(readOnly = true)
    public List<MandateView> history(TenantId tenantId, UUID clientId) {
        return jdbc.query("SELECT " + COLS + " FROM collagency_mandates WHERE tenant_id = ? AND client_id = ? ORDER BY created_at DESC",
                (rs, i) -> map(rs), tenantId.getValue(), clientId);
    }

    /** Refuses a placement the enforced mandate does not cover. No mandate, or an unenforced one: allowed. */
    public void requirePlacementAllowed(TenantId tenantId, UUID clientId, LocalDate placedDate) {
        MandateView v = current(tenantId, clientId);
        String problem = CollAgencyMandateRules.placementProblem(v == null ? null : v.mandate(), placedDate);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "OUTSIDE_MANDATE");
    }

    public void requirePlanAllowed(TenantId tenantId, UUID clientId, BigDecimal totalAgreed, BigDecimal balance,
                                   String frequency, int installments, LocalDate planStart) {
        MandateView v = current(tenantId, clientId);
        String problem = CollAgencyMandateRules.planProblem(v == null ? null : v.mandate(), totalAgreed, balance, frequency,
                installments, planStart, LocalDate.now());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "OUTSIDE_MANDATE");
    }
}
