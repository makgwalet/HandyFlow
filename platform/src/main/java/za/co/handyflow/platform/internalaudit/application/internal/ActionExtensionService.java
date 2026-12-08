package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Kind;
import za.co.handyflow.platform.internalaudit.domain.model.AuditActionPlan;
import za.co.handyflow.platform.internalaudit.domain.repository.AuditActionPlanRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Requests to move the due date of an action plan, and the approval, rejection or withdrawal of them (V1101). */
@Service
@RequiredArgsConstructor
public class ActionExtensionService {

    public record Extension(UUID id, UUID actionPlanId, String actionDescription, UUID requestedBy, Instant requestedAt, LocalDate fromDueDate,
                            LocalDate requestedDueDate, String reason, String status, boolean requiresHeadOfAudit, UUID decidedBy,
                            Instant decidedAt, String decisionNote, boolean separationWaived) {}

    private static final String SELECT = """
            SELECT e.id, e.action_plan_id, a.description, e.requested_by, e.requested_at, e.from_due_date, e.requested_due_date, e.reason, e.status,
                   e.requires_head_of_audit, e.decided_by, e.decided_at, e.decision_note, e.separation_waived
            FROM audit_action_extensions e JOIN audit_action_plans a ON a.id = e.action_plan_id
            """;

    private final JdbcTemplate jdbc;
    private final AuditActionPlanRepository plans;
    private final AuditTrailFacade trail;
    private final AuditApprovalNotifier notifier;

    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Johannesburg")); }

    private static Extension map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Extension((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), (UUID) rs.getObject(4), rs.getTimestamp(5).toInstant(),
                rs.getDate(6).toLocalDate(), rs.getDate(7).toLocalDate(), rs.getString(8), rs.getString(9), rs.getBoolean(10), (UUID) rs.getObject(11),
                rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toInstant(), rs.getString(13), rs.getBoolean(14));
    }

    @Transactional(readOnly = true)
    public List<Extension> forAction(TenantId tenant, UUID actionPlanId) {
        action(tenant, actionPlanId);
        return jdbc.query(SELECT + " WHERE e.tenant_id = ? AND e.action_plan_id = ? ORDER BY e.requested_at DESC", ActionExtensionService::map, tenant.getValue(), actionPlanId);
    }

    @Transactional(readOnly = true)
    public List<Extension> pending(TenantId tenant) {
        return jdbc.query(SELECT + " WHERE e.tenant_id = ? AND e.status = 'PENDING' ORDER BY e.requested_at", ActionExtensionService::map, tenant.getValue());
    }

    @Transactional
    public Extension request(TenantId tenant, UUID actionPlanId, LocalDate requestedDue, String reason, UUID userId, boolean isManager) {
        AuditActionPlan a = action(tenant, actionPlanId);
        if (!ExtensionRules.mayRequest(userId, a.getOwner(), isManager))
            throw new HandyFlowException("Only the owner of this action, or an audit manager, can ask for an extension.", HttpStatus.FORBIDDEN, "NOT_OWNER");
        String problem = ExtensionRules.requestProblem(a.getStatus(), a.getDueDate(), requestedDue, reason, today());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, ExtensionRules.INVALID_CODE);
        Boolean pending = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM audit_action_extensions WHERE action_plan_id = ? AND status = 'PENDING')", Boolean.class, actionPlanId);
        if (Boolean.TRUE.equals(pending))
            throw new HandyFlowException("An extension request for this action is already waiting for a decision.", HttpStatus.CONFLICT, "EXTENSION_PENDING");
        UUID id = UUID.randomUUID();
        boolean head = ExtensionRules.requiresHeadOfAudit(a.getExtensionCount());
        jdbc.update("""
                INSERT INTO audit_action_extensions (id, tenant_id, action_plan_id, requested_by, from_due_date, requested_due_date, reason, requires_head_of_audit)
                VALUES (?,?,?,?,?,?,?,?)
                """, id, tenant.getValue(), actionPlanId, userId, a.getDueDate(), requestedDue, reason.trim(), head);
        trail.record(tenant, "ACTION_EXTENSION_REQUESTED", "ACTION_PLAN", actionPlanId, Map.of("dueDate", a.getDueDate().toString()),
                Map.of("requestedDueDate", requestedDue.toString(), "reason", reason.trim(), "extensionsSoFar", a.getExtensionCount()));
        notifier.requested(tenant, Kind.EXTENSION, id, userId, "Move the due date of \"" + a.getDescription() + "\" from " + a.getDueDate() + " to " + requestedDue, reason, head);
        return get(tenant, id);
    }

    @Transactional
    public Extension approve(TenantId tenant, UUID extensionId, String note, UUID userId, boolean isAdmin) {
        Extension e = pendingOne(tenant, extensionId);
        AuditActionPlan a = action(tenant, e.actionPlanId());
        var decision = ExtensionRules.approval(e.requestedBy(), a.getOwner(), userId, isAdmin, ExtensionRules.requiresHeadOfAudit(a.getExtensionCount()), note);
        if (!decision.allowed())
            throw new HandyFlowException(decision.message(), ExtensionRules.HEAD_CODE.equals(decision.code()) ? HttpStatus.FORBIDDEN : HttpStatus.CONFLICT, decision.code());
        LocalDate before = a.getDueDate();
        try {
            a.extendTo(e.requestedDueDate());
        } catch (IllegalStateException ex) {
            throw new HandyFlowException(ex.getMessage(), HttpStatus.CONFLICT, "INVALID_STATUS");
        }
        plans.save(a);
        decide(extensionId, "APPROVED", userId, note, decision.waived());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("dueDate", a.getDueDate().toString()); after.put("extensionCount", a.getExtensionCount());
        if (note != null && !note.isBlank()) after.put("note", note.trim());
        trail.record(tenant, "ACTION_EXTENSION_APPROVED", "ACTION_PLAN", a.getId(), Map.of("dueDate", before.toString()), after);
        if (decision.waived())
            trail.record(tenant, "ACTION_EXTENSION_SEPARATION_WAIVED", "ACTION_PLAN", a.getId(), null, Map.of("reason", note.trim(), "by", String.valueOf(userId)));
        notifier.decided(tenant, Kind.EXTENSION, extensionId, e.requestedBy(), userId, "The due date of \"" + a.getDescription() + "\" moves from " + before + " to " + a.getDueDate(), true, note);
        return get(tenant, extensionId);
    }

    @Transactional
    public Extension reject(TenantId tenant, UUID extensionId, String note, UUID userId) {
        Extension e = pendingOne(tenant, extensionId);
        String problem = ExtensionRules.rejectProblem(note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, ExtensionRules.INVALID_CODE);
        decide(extensionId, "REJECTED", userId, note, false);
        trail.record(tenant, "ACTION_EXTENSION_REJECTED", "ACTION_PLAN", e.actionPlanId(), Map.of("requestedDueDate", e.requestedDueDate().toString()), Map.of("note", note.trim()));
        notifier.decided(tenant, Kind.EXTENSION, extensionId, e.requestedBy(), userId, "The request to move a due date to " + e.requestedDueDate() + " was declined", false, note);
        return get(tenant, extensionId);
    }

    /** The person who asked can take the request back while it is waiting. */
    @Transactional
    public Extension withdraw(TenantId tenant, UUID extensionId, UUID userId) {
        Extension e = pendingOne(tenant, extensionId);
        if (userId == null || !userId.equals(e.requestedBy()))
            throw new HandyFlowException("Only the person who asked for the extension can withdraw it.", HttpStatus.FORBIDDEN, "NOT_REQUESTER");
        decide(extensionId, "WITHDRAWN", userId, null, false);
        trail.record(tenant, "ACTION_EXTENSION_WITHDRAWN", "ACTION_PLAN", e.actionPlanId(), null, Map.of("requestedDueDate", e.requestedDueDate().toString()));
        return get(tenant, extensionId);
    }

    private void decide(UUID id, String status, UUID by, String note, boolean waived) {
        jdbc.update("UPDATE audit_action_extensions SET status = ?, decided_by = ?, decided_at = now(), decision_note = ?, separation_waived = ? WHERE id = ?",
                status, by, note == null || note.isBlank() ? null : note.trim(), waived, id);
    }

    private Extension get(TenantId tenant, UUID id) {
        return jdbc.query(SELECT + " WHERE e.tenant_id = ? AND e.id = ?", ActionExtensionService::map, tenant.getValue(), id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditActionExtension", id.toString()));
    }

    private Extension pendingOne(TenantId tenant, UUID id) {
        Extension e = get(tenant, id);
        if (!"PENDING".equals(e.status()))
            throw new HandyFlowException("This request has already been " + e.status().toLowerCase() + ".", HttpStatus.CONFLICT, "INVALID_STATUS");
        return e;
    }

    private AuditActionPlan action(TenantId tenant, UUID id) {
        return plans.findByTenantAndId(tenant.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("AuditActionPlan", id.toString()));
    }
}
