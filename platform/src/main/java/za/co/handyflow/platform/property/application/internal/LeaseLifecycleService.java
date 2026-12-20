package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.LeaseLifecycleRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The governed lease lifecycle (PR-15). Every move is checked by LeaseLifecycleRules, written to lease_status_history with who, when and why,
 * and nobody can set ACTIVE by editing a status. The system moves signed leases to SCHEDULED or ACTIVE on their start date.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LeaseLifecycleService {

    private final JdbcTemplate jdbc;
    private final PropertyService propertyService;
    private final LeaseHistory history;
    private final LeaseWorkflowSettings workflow;
    private final PropertyLeaseSigningService signing;
    private final org.springframework.transaction.support.TransactionTemplate tx;

    public record HistoryRow(String from, String to, String reason, String evidence, String by, Instant at) {}
    public record LifecycleView(UUID leaseId, String status, String lifecycle, boolean workflowOn, List<String> next, List<HistoryRow> history) {}

    private record Row(String status, String stage, LocalDate start) {}

    private Row row(TenantId t, UUID leaseId) {
        var r = jdbc.query("SELECT status, stage, start_date FROM leases WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL",
                (rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate()), leaseId, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Lease", leaseId.toString());
        return r.get(0);
    }

    /** Both parties have signed: the latest document of the lease is executed and every signer on it has signed. */
    boolean bothSigned(TenantId t, UUID leaseId) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM lease_documents d
                 WHERE d.lease_id = ? AND d.tenant_id = ? AND d.status = 'EXECUTED'
                   AND d.version = (SELECT max(version) FROM lease_documents WHERE lease_id = d.lease_id AND status <> 'VOID')
                   AND NOT EXISTS (SELECT 1 FROM lease_signers s WHERE s.document_id = d.id AND s.status <> 'SIGNED')
                """, Integer.class, leaseId, t.getValue());
        return n != null && n > 0;
    }

    private boolean hasOpenDocument(TenantId t, UUID leaseId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM lease_documents WHERE lease_id = ? AND tenant_id = ? AND status IN ('DRAFT','SENT')", Integer.class, leaseId, t.getValue());
        return n != null && n > 0;
    }

    /**
     * Called after the last signature is saved, in its own transaction so a problem starting the lease can never undo a signature:
     * PENDING_SIGNATURES becomes SIGNED, then SCHEDULED or ACTIVE by the start date. Anything missed is picked up by the nightly job.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void afterSigned(TenantId t, UUID leaseId) {
        Row r = row(t, leaseId);
        if ("PENDING_SIGNATURES".equals(r.status()) && bothSigned(t, leaseId)) systemMove(t, leaseId, "SIGNED", "Both parties signed");
        r = row(t, leaseId);
        String next = LeaseLifecycleRules.systemNext(r.status(), r.start(), LocalDate.now());
        if (next != null) systemMove(t, leaseId, next, "Start date " + r.start());
    }

    private boolean sameAsSubmitter(TenantId t, UUID leaseId, UUID user) {
        if (user == null) return false;
        var r = jdbc.queryForList("SELECT actor_id FROM lease_status_history WHERE tenant_id = ? AND lease_id = ? AND to_status = 'UNDER_REVIEW' ORDER BY created_at DESC LIMIT 1", UUID.class, t.getValue(), leaseId);
        return !r.isEmpty() && user.equals(r.get(0));
    }

    @Transactional(readOnly = true)
    public LifecycleView view(TenantId t, UUID leaseId, Set<String> perms, UUID user) {
        Row r = row(t, leaseId);
        String lc = LeaseLifecycleRules.effective(r.status(), r.stage());
        boolean same = sameAsSubmitter(t, leaseId, user);
        List<String> next = new ArrayList<>();
        for (String to : new TreeSet<>(LeaseLifecycleRules.NEXT.getOrDefault(lc, Set.of())))
            if (LeaseLifecycleRules.problem(lc, to, perms, false, "reason", "evidence", same, false, r.start(), LocalDate.now()) == null) next.add(to);
        List<HistoryRow> h = jdbc.query("SELECT from_status, to_status, reason, evidence, actor_label, created_at FROM lease_status_history WHERE tenant_id = ? AND lease_id = ? ORDER BY created_at, id",
                (rs, i) -> new HistoryRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()), t.getValue(), leaseId);
        return new LifecycleView(leaseId, r.status(), lc, workflow.enabled(t), next, h);
    }

    @Transactional
    public LifecycleView move(TenantId t, UUID leaseId, String to, String reason, String evidence, Set<String> perms, UUID user) {
        Row r = row(t, leaseId);
        String from = LeaseLifecycleRules.effective(r.status(), r.stage());
        String problem = LeaseLifecycleRules.problem(from, to, perms, false, reason, evidence, sameAsSubmitter(t, leaseId, user), false, r.start(), LocalDate.now());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "LEASE_MOVE_REFUSED");
        if ("PENDING_SIGNATURES".equals(to) && !hasOpenDocument(t, leaseId))
            throw new HandyFlowException("Prepare the lease document first (Signing section on the lease).", HttpStatus.BAD_REQUEST, "NO_DOCUMENT");
        apply(t, leaseId, from, to, clean(reason), clean(evidence), user, label(perms));
        return view(t, leaseId, perms, user);
    }

    /** The system's own moves (signing finished, start date reached). */
    @Transactional
    public void systemMove(TenantId t, UUID leaseId, String to, String reason) {
        Row r = row(t, leaseId);
        String from = LeaseLifecycleRules.effective(r.status(), r.stage());
        String problem = LeaseLifecycleRules.problem(from, to, Set.of(), true, reason, null, false, "SIGNED".equals(to) && bothSigned(t, leaseId), r.start(), LocalDate.now());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "LEASE_MOVE_REFUSED");
        apply(t, leaseId, from, to, reason, null, null, "SYSTEM");
    }

    private void apply(TenantId t, UUID leaseId, String from, String to, String reason, String evidence, UUID user, String label) {
        switch (to) {
            case "NOTICE_GIVEN", "RENEWAL_PENDING", "TERMINATION_PENDING" ->
                    jdbc.update("UPDATE leases SET stage = ?, updated_at = now() WHERE id = ? AND tenant_id = ?", to, leaseId, t.getValue());
            case "ACTIVE" -> {
                boolean starting = "SIGNED".equals(from) || "SCHEDULED".equals(from);
                jdbc.update("UPDATE leases SET status = 'ACTIVE', stage = NULL, updated_at = now() WHERE id = ? AND tenant_id = ?", leaseId, t.getValue());
                if (starting) propertyService.commenceLease(t, leaseId);
            }
            case "TERMINATED" -> {
                propertyService.terminateLease(t, leaseId, reason, false);
                history.clearStage(t, leaseId);
            }
            default -> {
                jdbc.update("UPDATE leases SET status = ?, stage = NULL, updated_at = now() WHERE id = ? AND tenant_id = ?", to, leaseId, t.getValue());
                // Sent back or cancelled: the signing links stop working and the open document is withdrawn.
                if (("DRAFT".equals(to) || "CANCELLED".equals(to)) && ("PENDING_SIGNATURES".equals(from) || "UNDER_REVIEW".equals(from) || "DRAFT".equals(from)))
                    for (UUID doc : jdbc.queryForList("SELECT id FROM lease_documents WHERE lease_id = ? AND tenant_id = ? AND status IN ('DRAFT','SENT')", UUID.class, leaseId, t.getValue()))
                        signing.voidDocument(t, doc, "Lease " + ("DRAFT".equals(to) ? "sent back to draft" : "cancelled"), user);
            }
        }
        history.record(t, leaseId, from, to, reason, evidence, user, label);
        log.info("[Property] lease={} {} -> {} by {}", leaseId, from, to, label);
    }

    /** Nightly: a signed lease becomes SCHEDULED before its start date and ACTIVE on it. One lease failing does not stop the rest. */
    public void runSystemMoves(TenantId t, LocalDate today) {
        for (UUID id : jdbc.queryForList("SELECT id FROM leases WHERE tenant_id = ? AND deleted_at IS NULL AND status = 'PENDING_SIGNATURES'", UUID.class, t.getValue())) {
            try { if (bothSigned(t, id)) tx.executeWithoutResult(st -> afterSigned(t, id)); }
            catch (Exception e) { log.error("[Property] lifecycle catch-up failed lease={}: {}", id, e.getMessage(), e); }
        }
        var rows = jdbc.query("SELECT id, status, start_date FROM leases WHERE tenant_id = ? AND deleted_at IS NULL AND status IN ('SIGNED','SCHEDULED')",
                (rs, i) -> new Object[]{(UUID) rs.getObject(1), rs.getString(2), rs.getDate(3).toLocalDate()}, t.getValue());
        for (Object[] x : rows) {
            UUID id = (UUID) x[0];
            String next = LeaseLifecycleRules.systemNext((String) x[1], (LocalDate) x[2], today);
            if (next == null) continue;
            try { final String to = next; final Object start = x[2]; tx.executeWithoutResult(st -> systemMove(t, id, to, "Start date " + start)); }
            catch (Exception e) { log.error("[Property] lifecycle move failed lease={}: {}", id, e.getMessage(), e); }
        }
    }

    private static String label(Set<String> perms) {
        return perms.contains("PROPERTY_ADMIN") ? "ADMINISTRATOR" : perms.contains("PROPERTY_APPROVE") && !perms.contains("PROPERTY_MANAGE") ? "REVIEWER" : "MANAGER";
    }
    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
