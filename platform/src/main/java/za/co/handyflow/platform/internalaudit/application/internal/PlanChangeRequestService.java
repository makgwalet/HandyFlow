package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Kind;
import za.co.handyflow.platform.internalaudit.domain.model.AnnualAuditPlan;
import za.co.handyflow.platform.internalaudit.domain.model.AuditPlanEntry;
import za.co.handyflow.platform.internalaudit.domain.model.AuditUniverseEntry;
import za.co.handyflow.platform.internalaudit.domain.repository.AnnualAuditPlanRepository;
import za.co.handyflow.platform.internalaudit.domain.repository.AuditPlanEntryRepository;
import za.co.handyflow.platform.internalaudit.domain.repository.AuditUniverseEntryRepository;
import za.co.handyflow.platform.internalaudit.dto.PlanChangeRequestDtos.PlanChangeRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Requests to add or change an entry of an approved plan, and their approval, rejection or withdrawal (V1131). */
@Service
@RequiredArgsConstructor
public class PlanChangeRequestService {

    public record PlanChange(UUID id, UUID planId, String changeType, UUID entryId, UUID universeEntryId, String areaName, Integer plannedQuarter,
                             String rationale, String entryStatus, String summary, String reason, UUID requestedBy, Instant requestedAt,
                             String status, UUID decidedBy, Instant decidedAt, String decisionNote, boolean separationWaived) {}

    private static final List<String> FIELDS = List.of("quarter", "rationale", "status");
    private static final String SELECT = """
            SELECT q.id, q.plan_id, q.change_type, q.entry_id, COALESCE(q.universe_entry_id, e.universe_entry_id), u.name, q.planned_quarter, q.rationale,
                   q.entry_status, q.summary, q.reason, q.requested_by, q.requested_at, q.status, q.decided_by, q.decided_at, q.decision_note, q.separation_waived
            FROM audit_plan_change_requests q
            LEFT JOIN audit_plan_entries e ON e.id = q.entry_id
            LEFT JOIN audit_universe_entries u ON u.id = COALESCE(q.universe_entry_id, e.universe_entry_id)
            """;

    private final JdbcTemplate jdbc;
    private final AnnualAuditPlanRepository plans;
    private final AuditPlanEntryRepository entries;
    private final AuditUniverseEntryRepository universe;
    private final AuditPlanChangeLog changeLog;
    private final AuditPlanVersions versions;
    private final AuditTrailFacade trail;
    private final AuditApprovalNotifier notifier;

    private static PlanChange map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new PlanChange((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), (UUID) rs.getObject(4), (UUID) rs.getObject(5), rs.getString(6),
                (Integer) rs.getObject(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), (UUID) rs.getObject(12),
                rs.getTimestamp(13).toInstant(), rs.getString(14), (UUID) rs.getObject(15), rs.getTimestamp(16) == null ? null : rs.getTimestamp(16).toInstant(),
                rs.getString(17), rs.getBoolean(18));
    }

    @Transactional(readOnly = true)
    public List<PlanChange> forPlan(TenantId tenant, UUID planId) {
        plan(tenant, planId);
        return jdbc.query(SELECT + " WHERE q.tenant_id = ? AND q.plan_id = ? ORDER BY q.requested_at DESC", PlanChangeRequestService::map, tenant.getValue(), planId);
    }

    @Transactional(readOnly = true)
    public List<PlanChange> pending(TenantId tenant) {
        return jdbc.query(SELECT + " WHERE q.tenant_id = ? AND q.status = 'PENDING' ORDER BY q.requested_at", PlanChangeRequestService::map, tenant.getValue());
    }

    @Transactional(readOnly = true)
    public List<AuditPlanVersions.Version> versions(TenantId tenant, UUID planId) {
        plan(tenant, planId);
        return versions.forPlan(tenant.getValue(), planId);
    }

    @Transactional
    public PlanChange request(TenantId tenant, UUID planId, PlanChangeRequest req, UUID userId) {
        AnnualAuditPlan plan = plan(tenant, planId);
        AuditPlanEntry current = null;
        String area, summary;
        Integer quarter = req.plannedQuarter();
        String rationale = req.rationale(), status = req.status();
        if ("CHANGE_ENTRY".equals(req.changeType())) {
            if (req.entryId() == null) throw invalid("Say which entry to change.");
            current = entries.findByTenantAndId(tenant.getValue(), req.entryId()).filter(x -> x.getPlanId().equals(planId))
                    .orElseThrow(() -> new ResourceNotFoundException("AuditPlanEntry", req.entryId().toString()));
            area = universe.findByTenantAndId(tenant.getValue(), current.getUniverseEntryId()).map(AuditUniverseEntry::getName).orElse("Unknown");
        } else if ("ADD_ENTRY".equals(req.changeType())) {
            if (req.universeEntryId() == null) throw invalid("Say which audit area to add.");
            area = universe.findByTenantAndId(tenant.getValue(), req.universeEntryId()).map(AuditUniverseEntry::getName)
                    .orElseThrow(() -> new ResourceNotFoundException("AuditUniverseEntry", req.universeEntryId().toString()));
        } else throw invalid("The change must be ADD_ENTRY or CHANGE_ENTRY.");

        String problem = PlanChangeRequestRules.requestProblem(plan.getStatus(), req.changeType(), quarter, status, rationale, req.reason(),
                current == null ? null : current.getPlannedQuarter(), current == null ? null : current.getStatus(), current == null ? null : current.getRationale());
        if (problem != null) throw new HandyFlowException(problem, "CLOSED".equals(plan.getStatus()) ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST,
                "CLOSED".equals(plan.getStatus()) ? PlanChangeRules.CLOSED_CODE : PlanChangeRequestRules.INVALID_CODE);

        if (current != null) {
            Map<String, Object> before = values(current.getPlannedQuarter(), current.getRationale(), current.getStatus());
            quarter = quarter != null ? quarter : current.getPlannedQuarter();
            rationale = rationale != null ? rationale : current.getRationale();
            status = status != null ? status : current.getStatus();
            summary = PlanChangeRules.summary(before, values(quarter, rationale, status), FIELDS);
        } else {
            summary = "add to the plan" + (quarter == null ? "" : " for quarter " + quarter);
        }
        boolean add = current == null;
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO audit_plan_change_requests (id, tenant_id, plan_id, change_type, entry_id, universe_entry_id, risk_assessment_id, planned_quarter,
                                                            rationale, entry_status, summary, reason, requested_by)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, id, tenant.getValue(), planId, req.changeType(), add ? null : current.getId(), add ? req.universeEntryId() : null,
                    add ? req.riskAssessmentId() : null, quarter, rationale, status, summary, req.reason().trim(), userId);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("A change for this " + (add ? "area" : "entry") + " is already waiting for a decision.", HttpStatus.CONFLICT, "PLAN_CHANGE_PENDING");
        }
        trail.record(tenant, "AUDIT_PLAN_CHANGE_REQUESTED", "PLAN", planId, null,
                Map.of("change", req.changeType(), "area", area, "summary", summary, "reason", req.reason().trim()));
        notifier.requested(tenant, Kind.PLAN_CHANGE, id, userId, area + ": " + summary, req.reason(), false);
        return get(tenant, id);
    }

    @Transactional
    public PlanChange approve(TenantId tenant, UUID requestId, String note, UUID approver) {
        PlanChange q = pendingOne(tenant, requestId);
        var decision = PlanChangeRequestRules.approval(q.requestedBy(), approver, note);
        if (!decision.allowed()) throw new HandyFlowException(decision.message(), HttpStatus.CONFLICT, decision.code());
        AnnualAuditPlan plan = plan(tenant, q.planId());
        String lock = PlanChangeRules.lockProblem(plan.getStatus());
        if (lock != null) throw new HandyFlowException(lock, HttpStatus.CONFLICT, PlanChangeRules.CLOSED_CODE);
        if ("DRAFT".equals(plan.getStatus()))
            throw new HandyFlowException("This plan is a draft again; reject the request and change the plan directly.", HttpStatus.CONFLICT, "INVALID_STATUS");

        if ("ADD_ENTRY".equals(q.changeType())) {
            AuditPlanEntry e = AuditPlanEntry.create(tenant.getValue(), q.planId(), q.universeEntryId(), riskAssessmentOf(requestId), q.plannedQuarter(), q.rationale());
            entries.saveAndFlush(e);
            changeLog.record(tenant.getValue(), q.planId(), "ENTRY_ADDED", e.getId(), q.areaName(), q.summary(), q.reason(), plan.getStatus(), q.requestedBy());
        } else {
            AuditPlanEntry e = entries.findByTenantAndId(tenant.getValue(), q.entryId()).orElseThrow(() -> new ResourceNotFoundException("AuditPlanEntry", q.entryId().toString()));
            Map<String, Object> before = values(e.getPlannedQuarter(), e.getRationale(), e.getStatus());
            e.change(q.plannedQuarter(), q.rationale(), q.entryStatus());
            String summary = PlanChangeRules.summary(before, values(e.getPlannedQuarter(), e.getRationale(), e.getStatus()), FIELDS);
            entries.saveAndFlush(e);
            if (!summary.isEmpty())
                changeLog.record(tenant.getValue(), q.planId(), "ENTRY_CHANGED", e.getId(), q.areaName(), summary, q.reason(), plan.getStatus(), q.requestedBy());
        }
        decide(requestId, "APPROVED", approver, note, decision.waived());
        int version = versions.snapshot(tenant.getValue(), q.planId(), "CHANGE", q.reason(), requestId, approver);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("change", q.changeType()); after.put("area", q.areaName()); after.put("summary", q.summary()); after.put("reason", q.reason());
        after.put("requestedBy", String.valueOf(q.requestedBy())); after.put("requestId", requestId.toString()); after.put("version", version);
        trail.record(tenant, "AUDIT_PLAN_CHANGED", "PLAN", q.planId(), null, after);
        if (decision.waived())
            trail.record(tenant, "AUDIT_PLAN_CHANGE_SEPARATION_WAIVED", "PLAN", q.planId(), null, Map.of("reason", note.trim(), "by", String.valueOf(approver)));
        notifier.decided(tenant, Kind.PLAN_CHANGE, requestId, q.requestedBy(), approver, q.areaName() + ": " + q.summary(), true, note);
        return get(tenant, requestId);
    }

    @Transactional
    public PlanChange reject(TenantId tenant, UUID requestId, String note, UUID userId) {
        PlanChange q = pendingOne(tenant, requestId);
        String problem = PlanChangeRequestRules.rejectProblem(note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, PlanChangeRequestRules.INVALID_CODE);
        decide(requestId, "REJECTED", userId, note, false);
        trail.record(tenant, "AUDIT_PLAN_CHANGE_REJECTED", "PLAN", q.planId(), Map.of("summary", q.summary()), Map.of("note", note.trim()));
        notifier.decided(tenant, Kind.PLAN_CHANGE, requestId, q.requestedBy(), userId, q.areaName() + ": " + q.summary() + " was declined", false, note);
        return get(tenant, requestId);
    }

    @Transactional
    public PlanChange withdraw(TenantId tenant, UUID requestId, UUID userId) {
        PlanChange q = pendingOne(tenant, requestId);
        if (userId == null || !userId.equals(q.requestedBy()))
            throw new HandyFlowException("Only the person who asked for the change can withdraw it.", HttpStatus.FORBIDDEN, "NOT_REQUESTER");
        decide(requestId, "WITHDRAWN", userId, null, false);
        trail.record(tenant, "AUDIT_PLAN_CHANGE_WITHDRAWN", "PLAN", q.planId(), null, Map.of("summary", q.summary()));
        return get(tenant, requestId);
    }

    private UUID riskAssessmentOf(UUID requestId) {
        return jdbc.queryForObject("SELECT risk_assessment_id FROM audit_plan_change_requests WHERE id = ?", UUID.class, requestId);
    }

    private static Map<String, Object> values(Integer quarter, String rationale, String status) {
        Map<String, Object> m = new HashMap<>();
        m.put("quarter", quarter); m.put("rationale", rationale); m.put("status", status);
        return m;
    }

    private static HandyFlowException invalid(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, PlanChangeRequestRules.INVALID_CODE); }

    private void decide(UUID id, String status, UUID by, String note, boolean waived) {
        jdbc.update("UPDATE audit_plan_change_requests SET status = ?, decided_by = ?, decided_at = now(), decision_note = ?, separation_waived = ? WHERE id = ?",
                status, by, note == null || note.isBlank() ? null : note.trim(), waived, id);
    }

    private PlanChange get(TenantId tenant, UUID id) {
        return jdbc.query(SELECT + " WHERE q.tenant_id = ? AND q.id = ?", PlanChangeRequestService::map, tenant.getValue(), id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditPlanChangeRequest", id.toString()));
    }

    private PlanChange pendingOne(TenantId tenant, UUID id) {
        PlanChange q = get(tenant, id);
        if (!"PENDING".equals(q.status()))
            throw new HandyFlowException("This request has already been " + q.status().toLowerCase() + ".", HttpStatus.CONFLICT, "INVALID_STATUS");
        return q;
    }

    private AnnualAuditPlan plan(TenantId tenant, UUID id) {
        return plans.findByTenantAndId(tenant.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("AnnualAuditPlan", id.toString()));
    }
}
