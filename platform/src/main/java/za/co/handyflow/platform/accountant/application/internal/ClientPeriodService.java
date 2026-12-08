package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/** Closes and reopens a client's accounting month. A closed month takes no new journals (see AccountantService.createJournal). */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientPeriodService {

    public record MonthRow(int year, int month, String status, long unpostedJournals, Instant closedAt, String closedBy,
                           String lastReopenReason) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;
    private final EngagementService engagements;
    private final SeparationOfDutiesChecker duties;

    @Transactional(readOnly = true)
    public List<MonthRow> months(TenantId tenantId, UUID clientId, int year) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        Map<Integer, String> status = new HashMap<>();
        Map<Integer, Instant> closedAt = new HashMap<>();
        Map<Integer, String> closedBy = new HashMap<>();
        jdbc.query("""
                SELECT p.period_month, p.status, p.closed_at, TRIM(COALESCE(u.first_name, '') || ' ' || COALESCE(u.last_name, ''))
                  FROM acc_periods p LEFT JOIN users u ON u.id = p.closed_by AND u.tenant_id = p.tenant_id
                 WHERE p.tenant_id = ? AND p.client_id = ? AND p.period_year = ?""", rs -> {
            int m = rs.getInt(1);
            status.put(m, rs.getString(2));
            if (rs.getTimestamp(3) != null) closedAt.put(m, rs.getTimestamp(3).toInstant());
            closedBy.put(m, rs.getString(4));
        }, t, clientId, year);
        Map<Integer, Long> unposted = new HashMap<>();
        jdbc.query("""
                SELECT p.period_month, COUNT(*) FROM prac_journals j JOIN acc_periods p ON p.id = j.period_id
                 WHERE j.tenant_id = ? AND j.client_id = ? AND p.period_year = ? AND j.status NOT IN ('POSTED', 'REVERSED')
                 GROUP BY p.period_month""", rs -> { unposted.put(rs.getInt(1), rs.getLong(2)); }, t, clientId, year);
        Map<Integer, String> reasons = new HashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (period_month) period_month, reason FROM acc_period_events
                 WHERE tenant_id = ? AND client_id = ? AND period_year = ? AND action = 'REOPEN'
                 ORDER BY period_month, acted_at DESC""", rs -> { reasons.put(rs.getInt(1), rs.getString(2)); }, t, clientId, year);
        List<MonthRow> out = new ArrayList<>();
        for (int m = 1; m <= 12; m++)
            out.add(new MonthRow(year, m, status.getOrDefault(m, "OPEN"), unposted.getOrDefault(m, 0L), closedAt.get(m), closedBy.get(m), reasons.get(m)));
        return out;
    }

    @Transactional
    public MonthRow close(TenantId tenantId, UUID clientId, int year, int month, UUID by, LocalDate today) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        requireClient(t, clientId);
        String status = statusOf(t, clientId, year, month);
        long unposted = unpostedIn(t, clientId, year, month);
        String problem = PeriodCloseRules.closeProblem(year, month, status, unposted, today);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CLOSE_REFUSED");
        int n = jdbc.update("UPDATE acc_periods SET status = 'LOCKED', closed_at = now(), closed_by = ? WHERE tenant_id = ? AND client_id = ? AND period_year = ? AND period_month = ?",
                by, t, clientId, year, month);
        if (n == 0)
            jdbc.update("INSERT INTO acc_periods (id, tenant_id, client_id, period_year, period_month, status, closed_at, closed_by) VALUES (gen_random_uuid(), ?, ?, ?, ?, 'LOCKED', now(), ?)",
                    t, clientId, year, month, by);
        event(t, clientId, year, month, "CLOSE", null, by);
        log.info("[Accountant] Client month closed client={} {}/{} by={}", clientId, month, year, by);
        return row(tenantId, clientId, year, month);
    }

    @Transactional
    public MonthRow reopen(TenantId tenantId, UUID clientId, int year, int month, String reason, UUID by) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        requireClient(t, clientId);
        String problem = PeriodCloseRules.reopenProblem(statusOf(t, clientId, year, month), reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "REOPEN_REFUSED");
        // A signed-off financial year has to be reopened through the engagement first.
        engagements.requireNotSignedOff(tenantId, clientId, year, month);
        // Second person: the one who closed the month cannot reopen it when someone else holds the reopen permission.
        // A practice with a single person holding it can still reopen; that is written to the audit trail.
        UUID closer = jdbc.query("SELECT closed_by FROM acc_periods WHERE tenant_id = ? AND client_id = ? AND period_year = ? AND period_month = ?",
                (rs, i) -> (UUID) rs.getObject(1), t, clientId, year, month).stream().findFirst().orElse(null);
        duties.require(tenantId, "ACCOUNTANT_PERIOD_REOPEN", closer, by,
                "You closed this month, so someone else must reopen it", "CLIENT_PERIOD", clientId,
                "Reopened " + month + "/" + year + " that the same person closed");
        jdbc.update("UPDATE acc_periods SET status = 'OPEN', closed_at = NULL, closed_by = NULL WHERE tenant_id = ? AND client_id = ? AND period_year = ? AND period_month = ?",
                t, clientId, year, month);
        event(t, clientId, year, month, "REOPEN", reason.trim(), by);
        log.warn("[Accountant] Client month REOPENED client={} {}/{} by={} reason={}", clientId, month, year, by, reason.trim());
        return row(tenantId, clientId, year, month);
    }

    private MonthRow row(TenantId tenantId, UUID clientId, int year, int month) {
        return months(tenantId, clientId, year).get(month - 1);
    }

    private void requireClient(UUID tenant, UUID clientId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM acc_clients WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, clientId, tenant);
        if (n == null || n == 0) throw new ResourceNotFoundException("Client", clientId.toString());
    }

    private String statusOf(UUID tenant, UUID clientId, int year, int month) {
        return jdbc.query("SELECT status FROM acc_periods WHERE tenant_id = ? AND client_id = ? AND period_year = ? AND period_month = ?",
                (rs, i) -> rs.getString(1), tenant, clientId, year, month).stream().findFirst().orElse(null);
    }

    private long unpostedIn(UUID tenant, UUID clientId, int year, int month) {
        Long n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM prac_journals j JOIN acc_periods p ON p.id = j.period_id
                 WHERE j.tenant_id = ? AND j.client_id = ? AND p.period_year = ? AND p.period_month = ? AND j.status NOT IN ('POSTED', 'REVERSED')""",
                Long.class, tenant, clientId, year, month);
        return n == null ? 0 : n;
    }

    private void event(UUID tenant, UUID clientId, int year, int month, String action, String reason, UUID by) {
        jdbc.update("INSERT INTO acc_period_events (tenant_id, client_id, period_year, period_month, action, reason, acted_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                tenant, clientId, year, month, action, reason, by);
    }
}
