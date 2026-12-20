package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.Lease;
import za.co.handyflow.platform.property.domain.model.LeaseRequestRules;
import za.co.handyflow.platform.property.domain.model.PropertyScopeRules;
import za.co.handyflow.platform.property.domain.repository.LeaseRepository;
import za.co.handyflow.platform.property.domain.repository.PropPortalAccessGrantRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Tenant requests to renew or end a lease, sent from the portal (PR-19). A request never changes the lease by itself:
 * staff read it, answer it (the tenant gets an email), and then use the normal Renew or Terminate steps. When the governed
 * lifecycle is on, accepting also moves a running lease to "notice given" or "renewal pending" so the step is visible.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyLeaseRequestService {

    public record RequestRow(UUID id, UUID leaseId, String lessee, String unit, String kind, LocalDate wantedDate, String note, String status,
                             OffsetDateTime requestedAt, OffsetDateTime decidedAt, String decisionNote) {}
    public record CreateRequest(String kind, LocalDate wantedDate, String note) {}

    private final JdbcTemplate jdbc;
    private final PropPortalAccessGrantRepository grants;
    private final LeaseRepository leases;
    private final NoticeService notices;
    private final PropertyMailer mailer;
    private final LeaseLifecycleService lifecycle;
    private final LeaseWorkflowSettings workflow;
    private final PropertyScopeService scope;

    // ── Tenant (portal) ─────────────────────────────────────────────────────

    private Lease access(UUID portalUser, UUID leaseId) {
        grants.findActiveGrant(portalUser, leaseId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this lease", HttpStatus.FORBIDDEN, "NO_ACCESS"));
        return leases.findLiveById(leaseId).orElseThrow(() -> new HandyFlowException("Lease not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    @Transactional(readOnly = true)
    public List<RequestRow> mine(UUID portalUser, UUID leaseId) {
        Lease l = access(portalUser, leaseId);
        return rows("WHERE r.lease_id = ? AND r.tenant_id = ? ORDER BY r.requested_at DESC", leaseId, l.getTenantId().getValue());
    }

    @Transactional
    public RequestRow create(UUID portalUser, UUID leaseId, CreateRequest req) {
        Lease l = access(portalUser, leaseId);
        if (!l.isActive()) throw new HandyFlowException("This lease has ended, so a request can no longer be sent.", HttpStatus.FORBIDDEN, "LEASE_ENDED");
        String kind = req.kind() == null ? null : req.kind().trim().toUpperCase();
        String note = req.note() == null || req.note().isBlank() ? null : req.note().trim();
        String problem = LeaseRequestRules.problem(kind, req.wantedDate(), LocalDate.now(), l.getEndDate(), note, notices.calendar());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "REQUEST_REFUSED");
        Integer open = jdbc.queryForObject("SELECT count(*) FROM lease_requests WHERE lease_id = ? AND kind = ? AND status = 'PENDING'", Integer.class, leaseId, kind);
        if (open != null && open > 0)
            throw new HandyFlowException("You already have a request like this waiting for an answer.", HttpStatus.CONFLICT, "REQUEST_OPEN");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO lease_requests (id, tenant_id, lease_id, kind, wanted_date, note, requested_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, l.getTenantId().getValue(), leaseId, kind, req.wantedDate(), note, portalUser);
        RequestRow row = rows("WHERE r.id = ?", id).get(0);
        tellStaff(l.getTenantId(), leaseId, row);
        return row;
    }

    @Transactional
    public void withdraw(UUID portalUser, UUID leaseId, UUID requestId) {
        Lease l = access(portalUser, leaseId);
        int n = jdbc.update("UPDATE lease_requests SET status = 'WITHDRAWN', decided_at = now() WHERE id = ? AND lease_id = ? AND tenant_id = ? AND status = 'PENDING'",
                requestId, leaseId, l.getTenantId().getValue());
        if (n == 0) throw new HandyFlowException("Only a request that has not been answered can be withdrawn.", HttpStatus.CONFLICT, "NOT_WITHDRAWABLE");
    }

    // ── Staff ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<RequestRow> staffList(TenantId t, String status, UUID leaseId) {
        List<UUID> only = scope.allowed(t);
        StringBuilder where = new StringBuilder("WHERE r.tenant_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(t.getValue());
        if (status != null && !status.isBlank()) { where.append(" AND r.status = ?"); args.add(status.toUpperCase()); }
        if (leaseId != null) { where.append(" AND r.lease_id = ?"); args.add(leaseId); }
        if (!only.isEmpty()) {
            where.append(" AND r.lease_id IN (SELECT ls.id FROM leases ls JOIN property_units pu ON pu.id = ls.unit_id WHERE pu.property_id IN (")
                    .append(PropertyScopeRules.placeholders(only.size())).append("))");
            args.addAll(only);
        }
        where.append(" ORDER BY CASE r.status WHEN 'PENDING' THEN 0 ELSE 1 END, r.requested_at DESC");
        return rows(where.toString(), args.toArray());
    }

    @Transactional
    public RequestRow decide(TenantId t, UUID requestId, boolean accept, String note, Set<String> perms, UUID user) {
        List<String[]> found = jdbc.query("SELECT status, kind, lease_id FROM lease_requests WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3)}, requestId, t.getValue());
        if (found.isEmpty()) throw new ResourceNotFoundException("Request", requestId.toString());
        String cleanNote = note == null || note.isBlank() ? null : note.trim();
        String problem = LeaseRequestRules.decisionProblem(found.get(0)[0], accept, cleanNote);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "DECISION_REFUSED");
        UUID leaseId = UUID.fromString(found.get(0)[2]);
        String kind = found.get(0)[1];
        List<UUID> only = scope.allowed(t);
        if (!only.isEmpty()) {
            List<UUID> prop = jdbc.queryForList("SELECT pu.property_id FROM leases ls JOIN property_units pu ON pu.id = ls.unit_id WHERE ls.id = ? AND ls.tenant_id = ?", UUID.class, leaseId, t.getValue());
            if (prop.isEmpty() || !PropertyScopeRules.allows(only, prop.get(0)))
                throw new HandyFlowException("You do not have access to this property", HttpStatus.FORBIDDEN, "PROPERTY_SCOPE");
        }
        int n = jdbc.update("UPDATE lease_requests SET status = ?, decided_by = ?, decided_at = now(), decision_note = ? WHERE id = ? AND tenant_id = ? AND status = 'PENDING'",
                accept ? "ACCEPTED" : "DECLINED", user, cleanNote, requestId, t.getValue());
        if (n == 0) throw new HandyFlowException("This request has already been answered.", HttpStatus.CONFLICT, "DECISION_REFUSED");
        if (accept && workflow.enabled(t)) showStage(t, leaseId, kind, requestId, perms, user);
        RequestRow row = rows("WHERE r.id = ?", requestId).get(0);
        tellTenant(t, leaseId, row, accept, cleanNote);
        return row;
    }

    /** Best effort: a running lease shows "notice given" or "renewal pending". If the move is not allowed, the answer still stands. */
    private void showStage(TenantId t, UUID leaseId, String kind, UUID requestId, Set<String> perms, UUID user) {
        try {
            lifecycle.move(t, leaseId, "TERMINATION".equals(kind) ? "NOTICE_GIVEN" : "RENEWAL_PENDING",
                    "Tenant request accepted", "Portal request " + requestId, perms, user);
        } catch (RuntimeException e) {
            log.info("[Property] Request {} accepted but the lease stage was not changed: {}", requestId, e.getMessage());
        }
    }

    // ── Emails ──────────────────────────────────────────────────────────────

    private void tellStaff(TenantId t, UUID leaseId, RequestRow row) {
        try {
            String to = mailer.staffAddress(t);
            if (to == null) return;
            String what = "TERMINATION".equals(row.kind()) ? "wants to end the lease on " : "asks to renew the lease until ";
            String subject = ("TERMINATION".equals(row.kind()) ? "Tenant request to end a lease: " : "Tenant request to renew a lease: ") + row.lessee();
            String html = PropertyEmailText.digest(mailer.fromName(t), LocalDate.now().toString(), List.of(new PropertyEmailText.DigestSection(subject, List.of(
                    row.lessee() + (row.unit().isBlank() ? "" : ", unit " + row.unit()), what + row.wantedDate(), row.note() == null ? "No note" : row.note()))));
            mailer.send(t, leaseId, "LEASE_REQUEST", row.id(), null, to, subject, html, null);
        } catch (RuntimeException e) {
            log.warn("[Property] Could not tell staff about request {}: {}", row.id(), e.getMessage());
        }
    }

    private void tellTenant(TenantId t, UUID leaseId, RequestRow row, boolean accept, String note) {
        try {
            List<String> email = jdbc.queryForList("SELECT lessee_email FROM leases WHERE id = ? AND tenant_id = ?", String.class, leaseId, t.getValue());
            if (email.isEmpty() || email.get(0) == null || email.get(0).isBlank()) return;
            String thing = "TERMINATION".equals(row.kind()) ? "ending your lease on " : "renewing your lease until ";
            String subject = "Your request: " + (accept ? "accepted" : "not accepted");
            List<String> lines = new ArrayList<>();
            lines.add("Your request about " + thing + row.wantedDate() + (accept ? " has been accepted." : " could not be accepted."));
            if (note != null) lines.add(note);
            if (accept) lines.add("We will be in touch about the next step.");
            String html = PropertyEmailText.digest(mailer.fromName(t), LocalDate.now().toString(), List.of(new PropertyEmailText.DigestSection(subject, lines)));
            mailer.send(t, leaseId, "LEASE_REQUEST", row.id(), 1, email.get(0), subject, html, null);
        } catch (RuntimeException e) {
            log.warn("[Property] Could not email the tenant about request {}: {}", row.id(), e.getMessage());
        }
    }

    private List<RequestRow> rows(String where, Object... args) {
        return jdbc.query("""
                SELECT r.id, r.lease_id, l.lessee_name, COALESCE(u.unit_number, ''), r.kind, r.wanted_date, r.note, r.status, r.requested_at, r.decided_at, r.decision_note
                  FROM lease_requests r JOIN leases l ON l.id = r.lease_id LEFT JOIN property_units u ON u.id = l.unit_id
                """ + where, (rs, i) -> new RequestRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getObject(6, LocalDate.class), rs.getString(7), rs.getString(8), rs.getObject(9, OffsetDateTime.class), rs.getObject(10, OffsetDateTime.class), rs.getString(11)), args);
    }
}
