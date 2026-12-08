package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Kind;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Formal acceptance of a register risk: the request, its approval, rejection or withdrawal, and what happens when the date passes (V1132). */
@Slf4j
@Service
@RequiredArgsConstructor
public class RiskAcceptanceService {

    public record Acceptance(UUID id, UUID riskId, String riskTitle, UUID riskOwnerId, String reason, LocalDate acceptedUntil, UUID requestedBy,
                             Instant requestedAt, String status, UUID decidedBy, Instant decidedAt, String decisionNote, boolean separationWaived,
                             Instant endedAt, String endReason) {}

    private static final String SELECT = """
            SELECT a.id, a.risk_id, r.title, r.owner_id, a.reason, a.accepted_until, a.requested_by, a.requested_at, a.status, a.decided_by, a.decided_at,
                   a.decision_note, a.separation_waived, a.ended_at, a.end_reason
            FROM audit_risk_acceptances a JOIN audit_risks r ON r.id = a.risk_id
            """;

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final AuditApprovalNotifier notifier;

    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Johannesburg")); }

    private static Acceptance map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Acceptance((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), (UUID) rs.getObject(4), rs.getString(5), rs.getDate(6).toLocalDate(),
                (UUID) rs.getObject(7), rs.getTimestamp(8).toInstant(), rs.getString(9), (UUID) rs.getObject(10),
                rs.getTimestamp(11) == null ? null : rs.getTimestamp(11).toInstant(), rs.getString(12), rs.getBoolean(13),
                rs.getTimestamp(14) == null ? null : rs.getTimestamp(14).toInstant(), rs.getString(15));
    }

    private record RiskRow(String title, String status, UUID owner) {}

    @Transactional(readOnly = true)
    public List<Acceptance> forRisk(TenantId tenant, UUID riskId) {
        risk(tenant, riskId);
        return jdbc.query(SELECT + " WHERE a.tenant_id = ? AND a.risk_id = ? ORDER BY a.requested_at DESC", RiskAcceptanceService::map, tenant.getValue(), riskId);
    }

    @Transactional(readOnly = true)
    public List<Acceptance> pending(TenantId tenant) {
        return jdbc.query(SELECT + " WHERE a.tenant_id = ? AND a.status = 'PENDING' ORDER BY a.requested_at", RiskAcceptanceService::map, tenant.getValue());
    }

    @Transactional
    public Acceptance request(TenantId tenant, UUID riskId, String reason, LocalDate until, UUID userId) {
        RiskRow r = risk(tenant, riskId);
        String problem = RiskAcceptanceRules.requestProblem(r.status(), reason, until, today());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, RiskAcceptanceRules.INVALID_CODE);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO audit_risk_acceptances (id, tenant_id, risk_id, reason, accepted_until, requested_by) VALUES (?,?,?,?,?,?)",
                    id, tenant.getValue(), riskId, reason.trim(), until, userId);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("An acceptance for this risk is already waiting for a decision.", HttpStatus.CONFLICT, "ACCEPTANCE_PENDING");
        }
        trail.record(tenant, "AUDIT_RISK_ACCEPTANCE_REQUESTED", "AUDIT_RISK", riskId, null, Map.of("riskTitle", r.title(), "acceptedUntil", until.toString(), "reason", reason.trim()));
        notifier.requested(tenant, Kind.RISK_ACCEPTANCE, id, userId, "Accept the risk \"" + r.title() + "\" until " + until, reason, false);
        return get(tenant, id);
    }

    @Transactional
    public Acceptance approve(TenantId tenant, UUID id, String note, UUID approver) {
        Acceptance a = pendingOne(tenant, id);
        var decision = RiskAcceptanceRules.approval(a.requestedBy(), a.riskOwnerId(), approver, note);
        if (!decision.allowed()) throw new HandyFlowException(decision.message(), HttpStatus.CONFLICT, decision.code());
        RiskRow r = risk(tenant, a.riskId());
        if (!"OPEN".equals(r.status()))
            throw new HandyFlowException("The risk is no longer open (it is " + r.status().toLowerCase() + "). Reject this request.", HttpStatus.CONFLICT, "STALE_REQUEST");
        if (!a.acceptedUntil().isAfter(today()))
            throw new HandyFlowException("The end date of this acceptance has passed. Reject it and ask again with a later date.", HttpStatus.CONFLICT, "STALE_REQUEST");
        jdbc.update("UPDATE audit_risks SET status = 'ACCEPTED', accepted_until = ?, accepted_by = ?, accepted_at = now(), updated_at = now() WHERE id = ?",
                a.acceptedUntil(), approver, a.riskId());
        decide(id, "APPROVED", approver, note, decision.waived());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", "ACCEPTED"); after.put("acceptedUntil", a.acceptedUntil().toString()); after.put("reason", a.reason());
        after.put("requestedBy", String.valueOf(a.requestedBy())); after.put("requestId", id.toString());
        trail.record(tenant, "AUDIT_RISK_ACCEPTED", "AUDIT_RISK", a.riskId(), Map.of("status", "OPEN"), after);
        if (decision.waived())
            trail.record(tenant, "AUDIT_RISK_ACCEPTANCE_SEPARATION_WAIVED", "AUDIT_RISK", a.riskId(), null, Map.of("reason", note.trim(), "by", String.valueOf(approver)));
        notifier.decided(tenant, Kind.RISK_ACCEPTANCE, id, a.requestedBy(), approver, "The risk \"" + r.title() + "\" is accepted until " + a.acceptedUntil(), true, note);
        return get(tenant, id);
    }

    @Transactional
    public Acceptance reject(TenantId tenant, UUID id, String note, UUID userId) {
        Acceptance a = pendingOne(tenant, id);
        String problem = RiskAcceptanceRules.rejectProblem(note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, RiskAcceptanceRules.INVALID_CODE);
        decide(id, "REJECTED", userId, note, false);
        trail.record(tenant, "AUDIT_RISK_ACCEPTANCE_REJECTED", "AUDIT_RISK", a.riskId(), null, Map.of("note", note.trim()));
        notifier.decided(tenant, Kind.RISK_ACCEPTANCE, id, a.requestedBy(), userId, "Accepting the risk \"" + a.riskTitle() + "\" was declined", false, note);
        return get(tenant, id);
    }

    @Transactional
    public Acceptance withdraw(TenantId tenant, UUID id, UUID userId) {
        Acceptance a = pendingOne(tenant, id);
        if (userId == null || !userId.equals(a.requestedBy()))
            throw new HandyFlowException("Only the person who asked can withdraw the request.", HttpStatus.FORBIDDEN, "NOT_REQUESTER");
        decide(id, "WITHDRAWN", userId, null, false);
        trail.record(tenant, "AUDIT_RISK_ACCEPTANCE_WITHDRAWN", "AUDIT_RISK", a.riskId(), null, null);
        return get(tenant, id);
    }

    /**
     * Called when a risk is taken out of ACCEPTED by editing it: clears the acceptance fields and marks the acceptance that applied as ended.
     * Runs inside the caller's transaction.
     */
    public void reopened(TenantId tenant, UUID riskId) {
        jdbc.update("UPDATE audit_risks SET accepted_until = NULL, accepted_by = NULL, accepted_at = NULL WHERE tenant_id = ? AND id = ?", tenant.getValue(), riskId);
        jdbc.update("UPDATE audit_risk_acceptances SET ended_at = now(), end_reason = 'REOPENED' WHERE tenant_id = ? AND risk_id = ? AND status = 'APPROVED' AND ended_at IS NULL",
                tenant.getValue(), riskId);
    }

    /** Daily: accepted risks whose end date has passed go back to OPEN and their owners are told. Returns how many were reopened. */
    @Transactional
    public int expireDue(LocalDate today) {
        record Due(UUID tenant, UUID id, String title, UUID owner, LocalDate until) {}
        List<Due> due = jdbc.query("SELECT tenant_id, id, title, owner_id, accepted_until FROM audit_risks WHERE status = 'ACCEPTED' AND accepted_until IS NOT NULL AND accepted_until < ?",
                (rs, i) -> new Due((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), (UUID) rs.getObject(4), rs.getDate(5).toLocalDate()), today);
        for (Due d : due) {
            TenantId tenant = TenantId.of(d.tenant());
            jdbc.update("UPDATE audit_risks SET status = 'OPEN', accepted_until = NULL, accepted_by = NULL, accepted_at = NULL, updated_at = now() WHERE id = ?", d.id());
            jdbc.update("UPDATE audit_risk_acceptances SET ended_at = now(), end_reason = 'EXPIRED' WHERE risk_id = ? AND status = 'APPROVED' AND ended_at IS NULL", d.id());
            trail.recordAs(tenant, "SYSTEM", null, "System", "AUDIT_RISK_ACCEPTANCE_EXPIRED", "AUDIT_RISK", d.id(), Map.of("status", "ACCEPTED", "acceptedUntil", d.until().toString()), Map.of("status", "OPEN"));
            notify(tenant, d.id(), d.owner(), "Risk acceptance has ended", "The acceptance of \"" + d.title() + "\" ended on " + d.until() + ". The risk is open again.");
        }
        return due.size();
    }

    /** Daily: the risk owner is reminded 30, 7 and 1 days before an acceptance ends. Returns how many reminders went out. */
    @Transactional(readOnly = true)
    public int remindEnding(LocalDate today) {
        int sent = 0;
        List<Object[]> rows = new ArrayList<>();
        jdbc.query("SELECT tenant_id, id, title, owner_id, accepted_until FROM audit_risks WHERE status = 'ACCEPTED' AND accepted_until IS NOT NULL AND accepted_until >= ? AND accepted_until <= ?",
                rs -> { rows.add(new Object[]{rs.getObject(1), rs.getObject(2), rs.getString(3), rs.getObject(4), rs.getDate(5).toLocalDate()}); },
                today, today.plusDays(RiskAcceptanceRules.REMIND_DAYS_BEFORE[0]));
        for (Object[] r : rows) {
            LocalDate until = (LocalDate) r[4];
            if (!RiskAcceptanceRules.reminderDue(until, today)) continue;
            notify(TenantId.of((UUID) r[0]), (UUID) r[1], (UUID) r[3], "Risk acceptance ends on " + until, "The acceptance of \"" + r[2] + "\" ends on " + until + ". Review it, or the risk returns to open.");
            sent++;
        }
        return sent;
    }

    private void notify(TenantId tenant, UUID riskId, UUID owner, String title, String message) {
        List<UUID> to = owner == null ? List.of() : List.of(owner);
        if (to.isEmpty()) {
            var admins = notifier.admins(tenant);
            to = admins.stream().map(za.co.handyflow.platform.notifications.application.Recipient::userId).filter(java.util.Objects::nonNull).toList();
        }
        notifier.toUsers(tenant, NotificationType.AUDIT_RISK_ACCEPTANCE_ENDING, title, message, riskId, to);
    }

    private void decide(UUID id, String status, UUID by, String note, boolean waived) {
        jdbc.update("UPDATE audit_risk_acceptances SET status = ?, decided_by = ?, decided_at = now(), decision_note = ?, separation_waived = ? WHERE id = ?",
                status, by, note == null || note.isBlank() ? null : note.trim(), waived, id);
    }

    private RiskRow risk(TenantId tenant, UUID id) {
        return jdbc.query("SELECT title, status, owner_id FROM audit_risks WHERE tenant_id = ? AND id = ?",
                (rs, i) -> new RiskRow(rs.getString(1), rs.getString(2), (UUID) rs.getObject(3)), tenant.getValue(), id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditRisk", id.toString()));
    }

    private Acceptance get(TenantId tenant, UUID id) {
        return jdbc.query(SELECT + " WHERE a.tenant_id = ? AND a.id = ?", RiskAcceptanceService::map, tenant.getValue(), id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditRiskAcceptance", id.toString()));
    }

    private Acceptance pendingOne(TenantId tenant, UUID id) {
        Acceptance a = get(tenant, id);
        if (!"PENDING".equals(a.status()))
            throw new HandyFlowException("This request has already been " + a.status().toLowerCase() + ".", HttpStatus.CONFLICT, "INVALID_STATUS");
        return a;
    }
}
