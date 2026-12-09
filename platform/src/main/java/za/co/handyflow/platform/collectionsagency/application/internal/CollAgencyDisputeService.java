package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.collectionsagency.domain.model.CollAgencyDebtorAccount;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Records disputes on debtor accounts, moves the account in and out of DISPUTED, and holds new payment plans while a dispute is open (if switched on). */
@Service
@RequiredArgsConstructor
public class CollAgencyDisputeService {

    private final JdbcTemplate jdbc;
    private final CollAgencyDebtorAccountService accountService;

    public record DisputeView(UUID id, UUID debtorAccountId, String debtorName, String accountReference, LocalDate raisedDate,
                              String raisedVia, String reason, String status, String outcome, String resolutionNote,
                              Instant resolvedAt) {}

    private static final String SELECT = "SELECT d.id, d.debtor_account_id, a.debtor_name, a.account_reference, d.raised_date, d.raised_via, d.reason, "
            + "d.status, d.outcome, d.resolution_note, d.resolved_at FROM collagency_disputes d JOIN collagency_debtor_accounts a ON a.id = d.debtor_account_id ";

    private DisputeView map(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Timestamp resolved = rs.getTimestamp(11);
        return new DisputeView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                rs.getDate(5).toLocalDate(), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10),
                resolved == null ? null : resolved.toInstant());
    }

    @Transactional
    public DisputeView raise(TenantId tenantId, UUID debtorAccountId, LocalDate raisedDate, String raisedVia, String reason, UUID userId) {
        CollAgencyDebtorAccount account = accountService.findActive(tenantId, debtorAccountId);
        boolean open = hasOpen(tenantId, debtorAccountId);
        String problem = CollAgencyDisputeRules.raiseProblem(account.getStatus(), open, raisedVia, reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "CANNOT_RAISE_DISPUTE");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO collagency_disputes (id, tenant_id, debtor_account_id, raised_date, raised_via, reason, previous_status, raised_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), debtorAccountId, java.sql.Date.valueOf(raisedDate != null ? raisedDate : LocalDate.now()),
                raisedVia, reason.trim(), account.getStatus(), userId);
        if (!"DISPUTED".equals(account.getStatus())) accountService.advanceStatus(tenantId, debtorAccountId, "DISPUTED");
        return get(tenantId, id);
    }

    @Transactional
    public DisputeView resolve(TenantId tenantId, UUID disputeId, String outcome, String note, UUID userId) {
        List<Object[]> rows = jdbc.query("SELECT debtor_account_id, previous_status, status FROM collagency_disputes WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)}, disputeId, tenantId.getValue());
        if (rows.isEmpty()) throw new ResourceNotFoundException("CollAgencyDispute", disputeId.toString());
        UUID accountId = (UUID) rows.get(0)[0];
        String previous = (String) rows.get(0)[1];
        String problem = CollAgencyDisputeRules.resolveProblem("OPEN".equals(rows.get(0)[2]), outcome, note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "CANNOT_RESOLVE_DISPUTE");
        jdbc.update("UPDATE collagency_disputes SET status = 'RESOLVED', outcome = ?, resolution_note = ?, resolved_by = ?, resolved_at = now() WHERE id = ? AND tenant_id = ?",
                outcome, note.trim(), userId, disputeId, tenantId.getValue());
        CollAgencyDebtorAccount account = accountService.findActive(tenantId, accountId);
        // Only move the account if it is still in the status this dispute put it in; staff may have moved it on since.
        if ("DISPUTED".equals(account.getStatus())) {
            accountService.advanceStatus(tenantId, accountId,
                    "DEBT_STANDS".equals(outcome) ? CollAgencyDisputeRules.statusAfterDebtStands(previous) : "RETURNED_TO_CLIENT");
        }
        return get(tenantId, disputeId);
    }

    @Transactional(readOnly = true)
    public DisputeView get(TenantId tenantId, UUID id) {
        List<DisputeView> rows = jdbc.query(SELECT + "WHERE d.id = ? AND d.tenant_id = ?", (rs, i) -> map(rs), id, tenantId.getValue());
        if (rows.isEmpty()) throw new ResourceNotFoundException("CollAgencyDispute", id.toString());
        return rows.get(0);
    }

    @Transactional(readOnly = true)
    public List<DisputeView> forAccount(TenantId tenantId, UUID debtorAccountId) {
        return jdbc.query(SELECT + "WHERE d.tenant_id = ? AND d.debtor_account_id = ? ORDER BY d.created_at DESC", (rs, i) -> map(rs),
                tenantId.getValue(), debtorAccountId);
    }

    @Transactional(readOnly = true)
    public List<DisputeView> open(TenantId tenantId) {
        return jdbc.query(SELECT + "WHERE d.tenant_id = ? AND d.status = 'OPEN' ORDER BY d.raised_date ASC", (rs, i) -> map(rs), tenantId.getValue());
    }

    private boolean hasOpen(TenantId tenantId, UUID accountId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM collagency_disputes WHERE tenant_id = ? AND debtor_account_id = ? AND status = 'OPEN'",
                Integer.class, tenantId.getValue(), accountId);
        return n != null && n > 0;
    }

    @Transactional(readOnly = true)
    public boolean holdEnforced(TenantId tenantId) {
        List<Boolean> rows = jdbc.query("SELECT hold_enforced FROM collagency_dispute_settings WHERE tenant_id = ?", (rs, i) -> rs.getBoolean(1), tenantId.getValue());
        return !rows.isEmpty() && rows.get(0);
    }

    @Transactional
    public boolean saveHoldEnforced(TenantId tenantId, boolean enforced) {
        jdbc.update("INSERT INTO collagency_dispute_settings (tenant_id, hold_enforced, updated_at) VALUES (?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET hold_enforced = EXCLUDED.hold_enforced, updated_at = now()", tenantId.getValue(), enforced);
        return enforced;
    }

    /** Refuses a new payment plan while the account is under dispute, when the tenant has switched the hold on. */
    public void requirePlanAllowed(TenantId tenantId, UUID debtorAccountId) {
        String problem = CollAgencyDisputeRules.planProblem(holdEnforced(tenantId), hasOpen(tenantId, debtorAccountId));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "ACCOUNT_ON_HOLD");
    }
}
