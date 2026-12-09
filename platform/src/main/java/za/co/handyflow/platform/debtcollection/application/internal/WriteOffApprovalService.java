package za.co.handyflow.platform.debtcollection.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.debtcollection.domain.model.DebtCollectionCase;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Optional two-person write-off. With the setting off (the default) nothing changes and the direct write-off keeps
 * working. With it on, a supervisor asks, and a different supervisor decides. Where nobody else holds
 * DEBTCOLLECTION_ADMIN the same person may approve, and that is recorded as a sole-approver exception.
 */
@Service
@RequiredArgsConstructor
public class WriteOffApprovalService {

    public static final String PERMISSION = "DEBTCOLLECTION_ADMIN";

    private final JdbcTemplate jdbc;
    private final DebtCollectionCaseService caseService;
    private final SeparationOfDutiesChecker duties;

    public record Request(UUID id, UUID caseId, String status, BigDecimal amount, String reason, UUID requestedBy, Instant requestedAt,
                          UUID decidedBy, Instant decidedAt, String decisionNote) {}

    @Transactional
    public Request request(TenantId tenantId, UUID caseId, BigDecimal amount, String reason, UUID actor) {
        requireActor(actor);
        DebtCollectionCase c = caseService.get(tenantId, caseId);
        String problem = WriteOffApprovalRules.requestProblem(c.getStatus(), amount, c.getTotalOutstanding(), reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "WRITE_OFF_REQUEST_INVALID");
        Integer open = jdbc.queryForObject("SELECT count(*) FROM debtcollection_write_off_requests WHERE tenant_id = ? AND case_id = ? AND status = 'PENDING'",
                Integer.class, tenantId.getValue(), caseId);
        if (open != null && open > 0) throw new HandyFlowException("A write-off for this case is already waiting for a decision.", HttpStatus.CONFLICT, "WRITE_OFF_ALREADY_PENDING");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO debtcollection_write_off_requests (id, tenant_id, case_id, amount, reason, requested_by) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), caseId, amount, reason.trim(), actor);
        return get(tenantId, id);
    }

    @Transactional
    public Request approve(TenantId tenantId, UUID requestId, String note, UUID actor) {
        requireActor(actor);
        Request r = lock(tenantId, requestId);
        DebtCollectionCase c = caseService.get(tenantId, r.caseId());
        String problem = WriteOffApprovalRules.approvalProblem(r.status(), c.getStatus(), r.amount(), c.getTotalOutstanding());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "WRITE_OFF_NOT_APPROVABLE");
        duties.require(tenantId, PERMISSION, r.requestedBy(), actor,
                "The person who asked for this write-off cannot approve it. Ask another supervisor.",
                "DC_WRITE_OFF", r.caseId(), "approved their own write-off of R" + r.amount() + " on case " + c.getCaseNumber());
        caseService.writeOffApproved(tenantId, r.caseId(), r.amount(), r.reason());
        jdbc.update("UPDATE debtcollection_write_off_requests SET status = 'APPROVED', decided_by = ?, decided_at = now(), decision_note = ? WHERE tenant_id = ? AND id = ?",
                actor, blank(note), tenantId.getValue(), requestId);
        return get(tenantId, requestId);
    }

    @Transactional
    public Request reject(TenantId tenantId, UUID requestId, String note, UUID actor) {
        requireActor(actor);
        Request r = lock(tenantId, requestId);
        String problem = WriteOffApprovalRules.rejectProblem(r.status(), note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "WRITE_OFF_NOT_REJECTABLE");
        jdbc.update("UPDATE debtcollection_write_off_requests SET status = 'REJECTED', decided_by = ?, decided_at = now(), decision_note = ? WHERE tenant_id = ? AND id = ?",
                actor, note.trim(), tenantId.getValue(), requestId);
        return get(tenantId, requestId);
    }

    @Transactional
    public Request cancel(TenantId tenantId, UUID requestId, UUID actor) {
        requireActor(actor);
        Request r = lock(tenantId, requestId);
        if (!"PENDING".equals(r.status())) throw new HandyFlowException("This request is already " + r.status() + ".", HttpStatus.CONFLICT, "WRITE_OFF_NOT_PENDING");
        if (!actor.equals(r.requestedBy())) throw new AccessDeniedException("Only the person who asked for the write-off can cancel it.");
        jdbc.update("UPDATE debtcollection_write_off_requests SET status = 'CANCELLED', decided_by = ?, decided_at = now() WHERE tenant_id = ? AND id = ?",
                actor, tenantId.getValue(), requestId);
        return get(tenantId, requestId);
    }

    @Transactional(readOnly = true)
    public List<Request> forCase(TenantId tenantId, UUID caseId) {
        return jdbc.query("SELECT * FROM debtcollection_write_off_requests WHERE tenant_id = ? AND case_id = ? ORDER BY requested_at DESC",
                this::map, tenantId.getValue(), caseId);
    }

    @Transactional(readOnly = true)
    public List<Request> pending(TenantId tenantId) {
        return jdbc.query("SELECT * FROM debtcollection_write_off_requests WHERE tenant_id = ? AND status = 'PENDING' ORDER BY requested_at",
                this::map, tenantId.getValue());
    }

    public record PendingRow(UUID id, UUID caseId, String caseNumber, String debtorName, BigDecimal outstanding, BigDecimal amount, String reason, UUID requestedBy, Instant requestedAt) {}

    /** Waiting requests with the case they belong to, oldest first. */
    @Transactional(readOnly = true)
    public List<PendingRow> pendingWithCase(TenantId tenantId) {
        return jdbc.query("SELECT r.id, r.case_id, c.case_number, c.debtor_name, c.total_outstanding, r.amount, r.reason, r.requested_by, r.requested_at "
                        + "FROM debtcollection_write_off_requests r JOIN debtcollection_cases c ON c.id = r.case_id AND c.tenant_id = r.tenant_id "
                        + "WHERE r.tenant_id = ? AND r.status = 'PENDING' ORDER BY r.requested_at",
                (rs, i) -> new PendingRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6),
                        rs.getString(7), rs.getObject(8, UUID.class), rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant()),
                tenantId.getValue());
    }

    @Transactional(readOnly = true)
    public Request get(TenantId tenantId, UUID id) {
        List<Request> rows = jdbc.query("SELECT * FROM debtcollection_write_off_requests WHERE tenant_id = ? AND id = ?", this::map, tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("WriteOffRequest", id.toString());
        return rows.get(0);
    }

    private Request lock(TenantId tenantId, UUID id) {
        List<Request> rows = jdbc.query("SELECT * FROM debtcollection_write_off_requests WHERE tenant_id = ? AND id = ? FOR UPDATE", this::map, tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("WriteOffRequest", id.toString());
        return rows.get(0);
    }

    private static void requireActor(UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private Request map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Request(rs.getObject("id", UUID.class), rs.getObject("case_id", UUID.class), rs.getString("status"), rs.getBigDecimal("amount"),
                rs.getString("reason"), rs.getObject("requested_by", UUID.class),
                rs.getTimestamp("requested_at") == null ? null : rs.getTimestamp("requested_at").toInstant(),
                rs.getObject("decided_by", UUID.class), rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(),
                rs.getString("decision_note"));
    }
}
