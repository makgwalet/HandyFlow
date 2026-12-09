package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Kind;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementLifecycleRules.Member;
import za.co.handyflow.platform.internalaudit.domain.model.AuditEngagement;
import za.co.handyflow.platform.internalaudit.domain.repository.AuditEngagementRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Independence declarations, the request to start an engagement and its approval, and the later moves (V1135). */
@Service
@RequiredArgsConstructor
public class EngagementLifecycleService {

    public record DeclarationView(UUID userId, String name, String role, Boolean hasConflict, String description, Instant declaredAt) {}
    public record StartRequestView(UUID id, String note, UUID requestedBy, Instant requestedAt, String status, UUID decidedBy, Instant decidedAt,
                                   String decisionNote, boolean separationWaived, boolean conflictsAccepted) {}
    public record Lifecycle(UUID engagementId, String name, String status, List<String> notReady, List<DeclarationView> team,
                            int conflicts, StartRequestView startRequest, boolean issuedReport) {}

    private static final String REQ_SELECT = "SELECT id, note, requested_by, requested_at, status, decided_by, decided_at, decision_note, separation_waived, conflicts_accepted FROM audit_engagement_start_requests ";

    private final AuditMethodologyService methodology;
    private final JdbcTemplate jdbc;
    private final AuditEngagementRepository engagements;
    private final AuditTrailFacade trail;
    private final AuditApprovalNotifier notifier;
    private final AuditEntitlementService entitlements;

    private static StartRequestView map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new StartRequestView((UUID) rs.getObject(1), rs.getString(2), (UUID) rs.getObject(3), rs.getTimestamp(4).toInstant(), rs.getString(5),
                (UUID) rs.getObject(6), rs.getTimestamp(7) == null ? null : rs.getTimestamp(7).toInstant(), rs.getString(8), rs.getBoolean(9), rs.getBoolean(10));
    }

    @Transactional(readOnly = true)
    public Lifecycle view(TenantId tenant, UUID engagementId) {
        AuditEngagement e = engagement(tenant, engagementId);
        List<Member> team = team(tenant, engagementId);
        Map<UUID, Boolean> latest = latest(tenant, engagementId);
        List<DeclarationView> rows = jdbc.query("""
                SELECT DISTINCT ON (d.user_id) d.user_id, d.has_conflict, d.description, d.declared_at
                  FROM audit_engagement_declarations d WHERE d.tenant_id = ? AND d.engagement_id = ? ORDER BY d.user_id, d.declared_at DESC""",
                (rs, i) -> new DeclarationView((UUID) rs.getObject(1), null, null, rs.getBoolean(2), rs.getString(3), rs.getTimestamp(4).toInstant()), tenant.getValue(), engagementId);
        Map<UUID, DeclarationView> byUser = new LinkedHashMap<>();
        rows.forEach(r -> byUser.put(r.userId(), r));
        List<DeclarationView> view = team.stream().map(m -> {
            DeclarationView d = byUser.get(m.userId());
            return new DeclarationView(m.userId(), m.name(), m.role(), d == null ? null : d.hasConflict(), d == null ? null : d.description(), d == null ? null : d.declaredAt());
        }).toList();
        StartRequestView req = jdbc.query(REQ_SELECT + "WHERE tenant_id = ? AND engagement_id = ? ORDER BY requested_at DESC LIMIT 1", EngagementLifecycleService::map,
                tenant.getValue(), engagementId).stream().findFirst().orElse(null);
        return new Lifecycle(engagementId, e.getName(), e.getStatus(), EngagementLifecycleRules.readiness(e.getObjectives(), e.getScope(), team, latest), view,
                EngagementLifecycleRules.conflicted(team, latest).size(), req, issuedReport(tenant, engagementId));
    }

    /** The person says whether they have a conflict. Only someone on the team can declare, and only for themselves. */
    @Transactional
    public Lifecycle declare(TenantId tenant, UUID engagementId, UUID userId, boolean hasConflict, String description) {
        engagement(tenant, engagementId);
        if (team(tenant, engagementId).stream().noneMatch(m -> m.userId().equals(userId)))
            throw new HandyFlowException("Only someone assigned to this engagement can declare for it.", HttpStatus.FORBIDDEN, "NOT_ON_TEAM");
        String problem = EngagementLifecycleRules.declarationProblem(hasConflict, description);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, EngagementLifecycleRules.INVALID_DECLARATION_CODE);
        jdbc.update("INSERT INTO audit_engagement_declarations (tenant_id, engagement_id, user_id, has_conflict, description) VALUES (?,?,?,?,?)",
                tenant.getValue(), engagementId, userId, hasConflict, hasConflict ? description.trim() : null);
        trail.record(tenant, "AUDIT_ENGAGEMENT_DECLARATION", "AUDIT_ENGAGEMENT", engagementId, null,
                Map.of("userId", userId.toString(), "hasConflict", hasConflict, "description", hasConflict ? description.trim() : ""));
        return view(tenant, engagementId);
    }

    @Transactional
    public Lifecycle requestStart(TenantId tenant, UUID engagementId, String note, UUID userId) {
        AuditEngagement e = engagement(tenant, engagementId);
        Lifecycle v = view(tenant, engagementId);
        String problem = EngagementLifecycleRules.requestProblem(e.getStatus(), v.notReady());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, EngagementLifecycleRules.NOT_READY_CODE);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO audit_engagement_start_requests (id, tenant_id, engagement_id, note, requested_by) VALUES (?,?,?,?,?)",
                    id, tenant.getValue(), engagementId, note == null || note.isBlank() ? null : note.trim(), userId);
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new HandyFlowException("A request to start this engagement is already waiting for a decision.", HttpStatus.CONFLICT, "START_PENDING");
        }
        trail.record(tenant, "AUDIT_ENGAGEMENT_START_REQUESTED", "AUDIT_ENGAGEMENT", engagementId, null, Map.of("conflicts", v.conflicts()));
        notifier.requested(tenant, Kind.ENGAGEMENT_START, id, userId, e.getName() + ": start fieldwork", note, false);
        return view(tenant, engagementId);
    }

    @Transactional
    public Lifecycle approveStart(TenantId tenant, UUID engagementId, UUID requestId, String note, UUID approver) {
        AuditEngagement e = engagement(tenant, engagementId);
        StartRequestView q = pendingRequest(tenant, engagementId, requestId);
        var decision = EngagementLifecycleRules.approval(q.requestedBy(), approver, note);
        if (!decision.allowed()) throw new HandyFlowException(decision.message(), HttpStatus.CONFLICT, decision.code());
        Lifecycle v = view(tenant, engagementId);
        String problem = EngagementLifecycleRules.requestProblem(e.getStatus(), v.notReady());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, EngagementLifecycleRules.NOT_READY_CODE);
        String conflict = EngagementLifecycleRules.conflictProblem(v.conflicts(), note);
        if (conflict != null) throw new HandyFlowException(conflict, HttpStatus.CONFLICT, EngagementLifecycleRules.CONFLICT_CODE);
        jdbc.update("UPDATE audit_engagement_start_requests SET status = 'APPROVED', decided_by = ?, decided_at = now(), decision_note = ?, separation_waived = ?, conflicts_accepted = ? WHERE id = ?",
                approver, note == null || note.isBlank() ? null : note.trim(), decision.waived(), v.conflicts() > 0, requestId);
        entitlements.requireRoom(tenant, AuditEntitlementRules.ENGAGEMENTS, 1);
        e.advanceStatus("FIELDWORK");
        engagements.saveAndFlush(e);
        trail.record(tenant, "AUDIT_ENGAGEMENT_STARTED", "AUDIT_ENGAGEMENT", engagementId, Map.of("status", "PLANNING"), Map.of("status", "FIELDWORK", "requestId", requestId.toString()));
        methodology.pinIfMissing(tenant, engagementId, approver);
        if (decision.waived())
            trail.record(tenant, "AUDIT_ENGAGEMENT_START_SEPARATION_WAIVED", "AUDIT_ENGAGEMENT", engagementId, null, Map.of("reason", note.trim(), "by", String.valueOf(approver)));
        if (v.conflicts() > 0)
            trail.record(tenant, "AUDIT_ENGAGEMENT_CONFLICTS_ACCEPTED", "AUDIT_ENGAGEMENT", engagementId, null, Map.of("reason", note.trim(), "conflicts", v.conflicts(), "by", String.valueOf(approver)));
        notifier.decided(tenant, Kind.ENGAGEMENT_START, requestId, q.requestedBy(), approver, e.getName() + ": start fieldwork", true, note);
        return view(tenant, engagementId);
    }

    @Transactional
    public Lifecycle rejectStart(TenantId tenant, UUID engagementId, UUID requestId, String note, UUID userId) {
        AuditEngagement e = engagement(tenant, engagementId);
        StartRequestView q = pendingRequest(tenant, engagementId, requestId);
        String problem = EngagementLifecycleRules.rejectProblem(note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_DECISION");
        jdbc.update("UPDATE audit_engagement_start_requests SET status = 'REJECTED', decided_by = ?, decided_at = now(), decision_note = ? WHERE id = ?", userId, note.trim(), requestId);
        trail.record(tenant, "AUDIT_ENGAGEMENT_START_REJECTED", "AUDIT_ENGAGEMENT", engagementId, null, Map.of("note", note.trim()));
        notifier.decided(tenant, Kind.ENGAGEMENT_START, requestId, q.requestedBy(), userId, e.getName() + ": start fieldwork was declined", false, note);
        return view(tenant, engagementId);
    }

    @Transactional
    public Lifecycle withdrawStart(TenantId tenant, UUID engagementId, UUID requestId, UUID userId) {
        StartRequestView q = pendingRequest(tenant, engagementId, requestId);
        if (userId == null || !userId.equals(q.requestedBy()))
            throw new HandyFlowException("Only the person who asked can withdraw the request.", HttpStatus.FORBIDDEN, "NOT_REQUESTER");
        jdbc.update("UPDATE audit_engagement_start_requests SET status = 'WITHDRAWN', decided_by = ?, decided_at = now() WHERE id = ?", userId, requestId);
        trail.record(tenant, "AUDIT_ENGAGEMENT_START_WITHDRAWN", "AUDIT_ENGAGEMENT", engagementId, null, Map.of());
        return view(tenant, engagementId);
    }

    /** FIELDWORK to REPORTING and back, and REPORTING to CLOSED. */
    @Transactional
    public Lifecycle move(TenantId tenant, UUID engagementId, String to, String reason, UUID userId) {
        AuditEngagement e = engagement(tenant, engagementId);
        String problem = EngagementLifecycleRules.moveProblem(e.getStatus(), to, issuedReport(tenant, engagementId), reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, EngagementLifecycleRules.INVALID_MOVE_CODE);
        if ("CLOSED".equals(to)) methodology.requireCompleteToClose(tenant, engagementId);
        String from = e.getStatus();
        e.advanceStatus(to);
        engagements.saveAndFlush(e);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", to);
        if (reason != null && !reason.isBlank()) after.put("reason", reason.trim());
        trail.record(tenant, "AUDIT_ENGAGEMENT_MOVED", "AUDIT_ENGAGEMENT", engagementId, Map.of("status", from), after);
        return view(tenant, engagementId);
    }

    private boolean issuedReport(TenantId tenant, UUID engagementId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM audit_reports WHERE tenant_id = ? AND engagement_id = ? AND status = 'ISSUED')",
                Boolean.class, tenant.getValue(), engagementId));
    }

    private List<Member> team(TenantId tenant, UUID engagementId) {
        return jdbc.query("""
                SELECT DISTINCT ON (a.user_id) a.user_id, COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown'), a.role
                  FROM audit_engagement_assignments a LEFT JOIN users u ON u.id = a.user_id
                 WHERE a.tenant_id = ? AND a.engagement_id = ? ORDER BY a.user_id, a.assigned_at""",
                (rs, i) -> new Member((UUID) rs.getObject(1), rs.getString(2), rs.getString(3)), tenant.getValue(), engagementId);
    }

    private Map<UUID, Boolean> latest(TenantId tenant, UUID engagementId) {
        Map<UUID, Boolean> m = new LinkedHashMap<>();
        jdbc.query("SELECT DISTINCT ON (user_id) user_id, has_conflict FROM audit_engagement_declarations WHERE tenant_id = ? AND engagement_id = ? ORDER BY user_id, declared_at DESC",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> m.put((UUID) rs.getObject(1), rs.getBoolean(2)), tenant.getValue(), engagementId);
        return m;
    }

    private StartRequestView pendingRequest(TenantId tenant, UUID engagementId, UUID requestId) {
        StartRequestView q = jdbc.query(REQ_SELECT + "WHERE tenant_id = ? AND engagement_id = ? AND id = ?", EngagementLifecycleService::map, tenant.getValue(), engagementId, requestId)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("AuditEngagementStartRequest", requestId.toString()));
        if (!"PENDING".equals(q.status()))
            throw new HandyFlowException("This request has already been " + q.status().toLowerCase() + ".", HttpStatus.CONFLICT, "INVALID_STATUS");
        return q;
    }

    private AuditEngagement engagement(TenantId tenant, UUID id) {
        return engagements.findByTenantAndId(tenant.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("AuditEngagement", id.toString()));
    }
}
