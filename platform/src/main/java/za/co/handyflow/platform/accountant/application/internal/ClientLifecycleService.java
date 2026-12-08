package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accountant.application.internal.ClientLifecycleRules.Facts;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/** A client's stage in the engagement (onboarding, active, paused, offboarding, closed) and the history of moves. */
@Service
@RequiredArgsConstructor
public class ClientLifecycleService {

    public record Event(String from, String to, String reason, boolean overridden, String blockers, UUID changedBy, Instant changedAt) {}
    public record View(UUID clientId, String stage, Instant since, String reason, List<String> nextStages, List<Event> history) {}
    public record Blockers(String stage, List<String> blockers) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;

    @Transactional(readOnly = true)
    public View view(TenantId tenantId, UUID clientId) {
        access.require(tenantId, clientId);
        return build(tenantId.getValue(), clientId);
    }

    /** What would stop a move to each reachable stage, so the screen can show it before anyone tries. */
    @Transactional(readOnly = true)
    public List<Blockers> readiness(TenantId tenantId, UUID clientId) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        String[] cur = current(t, clientId);
        Facts facts = facts(t, clientId);
        List<Blockers> out = new ArrayList<>();
        for (String to : ClientLifecycleRules.nextStages(cur[0], cur[1] != null))
            out.add(new Blockers(to, ClientLifecycleRules.blockers(cur[0], to, facts)));
        return out;
    }

    @Transactional
    public View move(TenantId tenantId, UUID clientId, String to, String reason, boolean override, boolean canOverride, UUID by) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        String[] cur = current(t, clientId);
        boolean recorded = cur[1] != null;
        List<String> blockers = ClientLifecycleRules.blockers(cur[0], to == null ? "" : to, facts(t, clientId));
        String problem = ClientLifecycleRules.moveProblem(cur[0], recorded, to, reason, blockers, override, canOverride);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "LIFECYCLE_MOVE");
        String why = reason == null || reason.isBlank() ? null : reason.trim();
        jdbc.update("""
                INSERT INTO acc_client_lifecycle (client_id, tenant_id, stage, since, reason, changed_by) VALUES (?, ?, ?, now(), ?, ?)
                ON CONFLICT (client_id) DO UPDATE SET stage = EXCLUDED.stage, since = now(), reason = EXCLUDED.reason, changed_by = EXCLUDED.changed_by""",
                clientId, t, to, why, by);
        jdbc.update("INSERT INTO acc_client_lifecycle_events (tenant_id, client_id, from_stage, to_stage, reason, overridden, blockers, changed_by) VALUES (?,?,?,?,?,?,?,?)",
                t, clientId, cur[0], to, why, !blockers.isEmpty(), blockers.isEmpty() ? null : String.join(" ", blockers), by);
        Boolean active = ClientLifecycleRules.activeAfter(to);
        if (active != null) jdbc.update("UPDATE acc_clients SET active = ?, updated_at = now() WHERE id = ? AND tenant_id = ?", active, clientId, t);
        return build(t, clientId);
    }

    private View build(UUID t, UUID clientId) {
        String[] cur = current(t, clientId);
        Instant[] since = {null};
        String[] reason = {null};
        jdbc.query("SELECT since, reason FROM acc_client_lifecycle WHERE client_id = ? AND tenant_id = ?", rs -> { since[0] = rs.getTimestamp(1).toInstant(); reason[0] = rs.getString(2); }, clientId, t);
        List<Event> history = jdbc.query("""
                SELECT from_stage, to_stage, reason, overridden, blockers, changed_by, changed_at FROM acc_client_lifecycle_events
                 WHERE client_id = ? AND tenant_id = ? ORDER BY changed_at DESC""",
                (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getTimestamp(7).toInstant()),
                clientId, t);
        return new View(clientId, cur[0], since[0], reason[0], new ArrayList<>(ClientLifecycleRules.nextStages(cur[0], cur[1] != null)), history);
    }

    /** {stage, recordedStage or null}. */
    private String[] current(UUID t, UUID clientId) {
        Boolean[] active = {null};
        jdbc.query("SELECT active FROM acc_clients WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", rs -> { active[0] = rs.getBoolean(1); }, clientId, t);
        if (active[0] == null) throw new ResourceNotFoundException("Client", clientId.toString());
        List<String> recorded = jdbc.query("SELECT stage FROM acc_client_lifecycle WHERE client_id = ? AND tenant_id = ?", (rs, i) -> rs.getString(1), clientId, t);
        String rec = recorded.isEmpty() ? null : recorded.get(0);
        return new String[]{ClientLifecycleRules.current(rec, active[0]), rec};
    }

    private Facts facts(UUID t, UUID clientId) {
        boolean[] fica = {false};
        jdbc.query("SELECT fica_completed FROM acc_clients WHERE id = ? AND tenant_id = ?", rs -> { fica[0] = rs.getBoolean(1); }, clientId, t);
        int letters = one("SELECT COUNT(*) FROM acc_practice_letters WHERE tenant_id = ? AND client_id = ? AND status = 'ACCEPTED'", t, clientId);
        int[] unbilled = {0};
        BigDecimal[] unbilledValue = {BigDecimal.ZERO};
        jdbc.query("SELECT COUNT(*), COALESCE(SUM(hours * hourly_rate), 0) FROM acc_time_entries WHERE tenant_id = ? AND client_id = ? AND status = 'UNBILLED' AND billable",
                rs -> { unbilled[0] = rs.getInt(1); unbilledValue[0] = rs.getBigDecimal(2); }, t, clientId);
        int[] unpaid = {0};
        BigDecimal[] balance = {BigDecimal.ZERO};
        jdbc.query("""
                SELECT COUNT(*), COALESCE(SUM(GREATEST(f.total - f.credited_amount - COALESCE((SELECT SUM(p.amount) FROM acc_payments_received p WHERE p.fee_note_id = f.id), 0), 0)), 0)
                  FROM acc_fee_notes f WHERE f.tenant_id = ? AND f.client_id = ? AND f.status IN ('SENT','PARTIAL','OVERDUE')""",
                rs -> { unpaid[0] = rs.getInt(1); balance[0] = rs.getBigDecimal(2); }, t, clientId);
        int deadlines = one("SELECT COUNT(*) FROM acc_tax_deadlines WHERE tenant_id = ? AND client_id = ? AND status IN ('PENDING','OVERDUE')", t, clientId);
        int docs = one("SELECT COUNT(*) FROM acc_document_requests WHERE tenant_id = ? AND client_id = ? AND status IN ('PENDING','PARTIAL')", t, clientId);
        return new Facts(fica[0], letters > 0, unbilled[0], unbilledValue[0], unpaid[0], balance[0], deadlines, docs);
    }

    private int one(String sql, Object... args) { Integer n = jdbc.queryForObject(sql, Integer.class, args); return n == null ? 0 : n; }
}
