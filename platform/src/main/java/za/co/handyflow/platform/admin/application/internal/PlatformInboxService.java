package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.domain.model.AdminAuditLog;
import za.co.handyflow.platform.admin.domain.repository.AdminAuditLogRepository;
import za.co.handyflow.platform.admin.dto.PlatformInboxDtos.*;
import za.co.handyflow.platform.desk.DeskPlatformFacade;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.*;
import java.util.stream.Collectors;

/**
 * HandyFlow's support inbox for INTERNAL Desk tickets across companies. It is a platform capability, not a Desk feature:
 * <ul>
 *   <li>access is decided from the admin's own record and an explicit grant, never from the token's role claim;</li>
 *   <li>the only door into a company's Desk is {@link DeskPlatformFacade}, which hides confidential tickets, internal notes
 *       and every other record;</li>
 *   <li>every call, including lists and refused attempts, lands in {@code platform_inbox_access_log};</li>
 *   <li>changes are also written to the general admin audit trail.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class PlatformInboxService {

    private final JdbcTemplate jdbc;
    private final DeskPlatformFacade desk;
    private final PlatformInboxLog log;
    private final AdminAuditLogRepository auditRepo;

    // ── Access ────────────────────────────────────────────────────────────────

    private Optional<Staff> staffOf(UUID adminId) {
        List<Staff> r = jdbc.query("SELECT a.id, a.email, a.full_name, a.role, g.can_view_attachments FROM admin_users a "
                        + "JOIN platform_inbox_grants g ON g.admin_user_id = a.id "
                        + "WHERE a.id = ? AND a.active = TRUE AND g.revoked_at IS NULL",
                (rs, i) -> new Staff(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5)), adminId);
        return r == null || r.isEmpty() ? Optional.empty() : Optional.of(r.get(0));
    }

    /** The caller must be an active admin whose own record carries a support role and an unrevoked inbox grant. */
    Staff requireAccess(UUID adminId, String adminEmail, String ip) {
        Optional<Staff> s = staffOf(adminId);
        if (s.isEmpty() || !PlatformInboxRules.roleMaySupport(s.get().role())) {
            try {
                log.record(adminId, adminEmail, null, null, "ACCESS_DENIED", null, "No active support role and inbox grant", ip);
            } catch (RuntimeException ignored) { /* an unknown admin id cannot be logged; the refusal still stands */ }
            throw new HandyFlowException("You do not have access to the support inbox", HttpStatus.FORBIDDEN, "PLATFORM_INBOX_FORBIDDEN");
        }
        return s.get();
    }

    private void audit(Staff s, String action, UUID tenantId, UUID ticketId, String details, String ip) {
        auditRepo.save(AdminAuditLog.create(s.id(), s.email(), "INBOX_" + action, "TICKET",
                ticketId == null ? null : ticketId.toString(), tenantId == null ? null : tenantId.toString(), details, ip));
    }

    // ── List ──────────────────────────────────────────────────────────────────

    private UUID tenantFilter(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String v = raw.strip();
        try { return UUID.fromString(v); } catch (IllegalArgumentException ignored) { /* a slug or a name */ }
        List<UUID> ids = jdbc.query("SELECT id FROM tenants WHERE slug = ? OR name ILIKE ? ORDER BY (slug = ?) DESC LIMIT 2",
                (rs, i) -> rs.getObject(1, UUID.class), v, v, v);
        if (ids == null || ids.isEmpty()) return new UUID(0, 0); // matches nothing
        if (ids.size() > 1 && jdbc.queryForObject("SELECT count(*) FROM tenants WHERE slug = ?", Integer.class, v) == 0) {
            throw new HandyFlowException("More than one company matches; use the company's slug", HttpStatus.BAD_REQUEST, "AMBIGUOUS_TENANT");
        }
        return ids.get(0);
    }

    private Set<UUID> idsOf(String sql, Object... args) {
        List<UUID> ids = jdbc.query(sql, (rs, i) -> rs.getObject(1, UUID.class), args);
        return ids == null ? new HashSet<>() : new HashSet<>(ids);
    }

    public InboxPage list(UUID adminId, String adminEmail, String ip, String tenant, String status, String priority,
                          Integer minAgeDays, String text, String assigned, Boolean escalated, int page, int size) {
        Staff me = requireAccess(adminId, adminEmail, ip);
        UUID tenantId = tenantFilter(tenant);
        String a = PlatformInboxRules.assignedFilter(assigned);
        Set<UUID> only = null, exclude = null;
        if (a != null && a.equals("unassigned")) {
            exclude = idsOf("SELECT ticket_id FROM platform_incident_state WHERE assigned_admin_id IS NOT NULL");
        } else if (a != null) {
            only = idsOf("SELECT ticket_id FROM platform_incident_state WHERE assigned_admin_id = ?",
                    a.equals("me") ? me.id() : UUID.fromString(a));
        }
        if (Boolean.TRUE.equals(escalated)) {
            Set<UUID> esc = idsOf("SELECT ticket_id FROM platform_incident_state WHERE escalation <> 'NONE'");
            if (only == null) only = esc; else only.retainAll(esc);
        }
        DeskPlatformFacade.Page p = desk.search(new DeskPlatformFacade.Filter(tenantId, status, priority, minAgeDays, text, only, exclude, page, size));
        Map<UUID, String[]> tenants = new HashMap<>();
        for (DeskPlatformFacade.Summary s : p.items()) tenants.computeIfAbsent(s.tenantId(), this::tenantNames);
        Map<UUID, Object[]> states = new HashMap<>();
        if (!p.items().isEmpty()) {
            String marks = p.items().stream().map(x -> "?").collect(Collectors.joining(","));
            jdbc.query("SELECT s.ticket_id, s.assigned_admin_id, a.full_name, s.escalation FROM platform_incident_state s "
                            + "LEFT JOIN admin_users a ON a.id = s.assigned_admin_id WHERE s.ticket_id IN (" + marks + ")",
                    rs -> { states.put(rs.getObject(1, UUID.class), new Object[]{rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4)}); },
                    p.items().stream().map(DeskPlatformFacade.Summary::id).toArray());
        }
        List<InboxRow> rows = p.items().stream().map(s -> {
            String[] t = tenants.get(s.tenantId());
            Object[] st = states.get(s.id());
            return new InboxRow(s, t[0], t[1], st == null ? null : (UUID) st[0], st == null ? null : (String) st[1],
                    st == null ? "NONE" : (String) st[2]);
        }).toList();
        String detail = "tenant=" + tenant + " status=" + status + " priority=" + priority + " age>=" + minAgeDays
                + " assigned=" + assigned + " escalated=" + escalated + " text=" + (text == null || text.isBlank() ? "-" : "yes") + " -> " + rows.size();
        log.record(me.id(), me.email(), tenantId, null, "LIST", null, detail, ip);
        return new InboxPage(rows, p.total(), p.page(), p.size());
    }

    private String[] tenantNames(UUID id) {
        List<String[]> r = jdbc.query("SELECT name, slug FROM tenants WHERE id = ?", (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, id);
        return r == null || r.isEmpty() ? new String[]{"(unknown company)", ""} : r.get(0);
    }

    // ── Detail ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public InboxDetail detail(UUID adminId, String adminEmail, String ip, UUID ticketId) {
        Staff me = requireAccess(adminId, adminEmail, ip);
        DeskPlatformFacade.Detail d = desk.detail(ticketId).orElseThrow(() -> new HandyFlowException("Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        UUID tenantId = d.summary().tenantId();
        log.record(me.id(), me.email(), tenantId, ticketId, "VIEW", null, null, ip);
        List<TenantContext> t = jdbc.query("SELECT id, name, slug, email, status, usage_tier FROM tenants WHERE id = ?",
                (rs, i) -> new TenantContext(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), List.of()), tenantId);
        List<String> modules = jdbc.queryForList("SELECT module_key FROM tenant_modules WHERE tenant_id = ? AND status IN ('ACTIVE','TRIAL') ORDER BY module_key",
                String.class, tenantId);
        TenantContext tc = t == null || t.isEmpty() ? null
                : new TenantContext(t.get(0).id(), t.get(0).name(), t.get(0).slug(), t.get(0).email(), t.get(0).status(), t.get(0).usageTier(), modules);
        List<PlatformState> st = jdbc.query("SELECT s.assigned_admin_id, a.full_name, s.assigned_at, s.escalation, s.escalated_at, e.full_name, s.escalation_reason "
                        + "FROM platform_incident_state s LEFT JOIN admin_users a ON a.id = s.assigned_admin_id LEFT JOIN admin_users e ON e.id = s.escalated_by "
                        + "WHERE s.ticket_id = ?",
                (rs, i) -> new PlatformState(rs.getObject(1, UUID.class), rs.getString(2), ts(rs.getTimestamp(3)), rs.getString(4),
                        ts(rs.getTimestamp(5)), rs.getString(6), rs.getString(7)), ticketId);
        PlatformState state = st == null || st.isEmpty() ? new PlatformState(null, null, null, "NONE", null, null, null) : st.get(0);
        List<PlatformNote> notes = jdbc.query("SELECT id, author_name, body, created_at FROM platform_incident_notes WHERE ticket_id = ? ORDER BY created_at",
                (rs, i) -> new PlatformNote(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()), ticketId);
        return new InboxDetail(d, tc, state, notes == null ? List.of() : notes);
    }

    private static java.time.Instant ts(java.sql.Timestamp t) { return t == null ? null : t.toInstant(); }

    private UUID tenantOf(UUID ticketId) {
        return desk.detail(ticketId).map(d -> d.summary().tenantId())
                .orElseThrow(() -> new HandyFlowException("Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    // ── Changes ───────────────────────────────────────────────────────────────

    @Transactional
    public void reply(UUID adminId, String adminEmail, String ip, UUID ticketId, String message) {
        Staff me = requireAccess(adminId, adminEmail, ip);
        UUID tenantId = tenantOf(ticketId);
        desk.reply(ticketId, "HandyFlow Support (" + me.fullName() + ")", message);
        log.record(me.id(), me.email(), tenantId, ticketId, "REPLY", null, "Reply of " + message.strip().length() + " characters", ip);
        audit(me, "REPLY", tenantId, ticketId, null, ip);
    }

    @Transactional
    public void resolve(UUID adminId, String adminEmail, String ip, UUID ticketId) {
        Staff me = requireAccess(adminId, adminEmail, ip);
        UUID tenantId = tenantOf(ticketId);
        desk.resolve(ticketId);
        log.record(me.id(), me.email(), tenantId, ticketId, "RESOLVE", null, null, ip);
        audit(me, "RESOLVE", tenantId, ticketId, null, ip);
    }

    @Transactional
    public void assign(UUID adminId, String adminEmail, String ip, UUID ticketId, UUID assignTo) {
        Staff me = requireAccess(adminId, adminEmail, ip);
        UUID tenantId = tenantOf(ticketId);
        Staff to = staffOf(assignTo).filter(x -> PlatformInboxRules.roleMaySupport(x.role()))
                .orElseThrow(() -> new HandyFlowException("That person cannot work the support inbox", HttpStatus.BAD_REQUEST, "INVALID_ASSIGNEE"));
        jdbc.update("INSERT INTO platform_incident_state (ticket_id, tenant_id, assigned_admin_id, assigned_at, updated_at) VALUES (?, ?, ?, NOW(), NOW()) "
                + "ON CONFLICT (ticket_id) DO UPDATE SET assigned_admin_id = EXCLUDED.assigned_admin_id, assigned_at = NOW(), updated_at = NOW()",
                ticketId, tenantId, to.id());
        log.record(me.id(), me.email(), tenantId, ticketId, "ASSIGN", null, "Assigned to " + to.fullName(), ip);
        audit(me, "ASSIGN", tenantId, ticketId, "{\"assignedTo\":\"" + to.id() + "\"}", ip);
    }

    @Transactional
    public void escalate(UUID adminId, String adminEmail, String ip, UUID ticketId, String level, String reason) {
        Staff me = requireAccess(adminId, adminEmail, ip);
        UUID tenantId = tenantOf(ticketId);
        String lvl = PlatformInboxRules.cleanEscalationLevel(level);
        String why = PlatformInboxRules.cleanReason(reason);
        if (lvl == null) throw new HandyFlowException("Escalation level must be TIER2 or ENGINEERING", HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        if (why == null) throw new HandyFlowException("Say why you are escalating (at least " + PlatformInboxRules.MIN_REASON + " characters)", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        jdbc.update("INSERT INTO platform_incident_state (ticket_id, tenant_id, escalation, escalated_at, escalated_by, escalation_reason, updated_at) VALUES (?, ?, ?, NOW(), ?, ?, NOW()) "
                + "ON CONFLICT (ticket_id) DO UPDATE SET escalation = EXCLUDED.escalation, escalated_at = NOW(), escalated_by = EXCLUDED.escalated_by, "
                + "escalation_reason = EXCLUDED.escalation_reason, updated_at = NOW()", ticketId, tenantId, lvl, me.id(), why);
        log.record(me.id(), me.email(), tenantId, ticketId, "ESCALATE", why, "Escalated to " + lvl, ip);
        audit(me, "ESCALATE", tenantId, ticketId, "{\"level\":\"" + lvl + "\"}", ip);
    }

    @Transactional
    public void addNote(UUID adminId, String adminEmail, String ip, UUID ticketId, String note) {
        Staff me = requireAccess(adminId, adminEmail, ip);
        UUID tenantId = tenantOf(ticketId);
        String body = PlatformInboxRules.cleanNote(note);
        if (body == null) throw new HandyFlowException("A note needs text of up to " + PlatformInboxRules.MAX_NOTE + " characters", HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        jdbc.update("INSERT INTO platform_incident_notes (id, ticket_id, tenant_id, author_admin_id, author_name, body, created_at) VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, NOW())",
                ticketId, tenantId, me.id(), me.fullName(), body);
        log.record(me.id(), me.email(), tenantId, ticketId, "NOTE", null, null, ip);
    }

    // ── Files ─────────────────────────────────────────────────────────────────

    /** Content of a company's attached file. Needs the separate file grant and a written reason, and is logged either way. */
    @Transactional
    public DeskPlatformFacade.FileContent downloadFile(UUID adminId, String adminEmail, String ip, UUID ticketId, UUID attachmentId, String reason) {
        Staff me = requireAccess(adminId, adminEmail, ip);
        UUID tenantId = tenantOf(ticketId);
        if (!me.canViewAttachments()) {
            log.record(me.id(), me.email(), tenantId, ticketId, "ATTACHMENT_DENIED", reason, "No file permission", ip);
            throw new HandyFlowException("You have not been given permission to open company files", HttpStatus.FORBIDDEN, "ATTACHMENT_FORBIDDEN");
        }
        String why = PlatformInboxRules.cleanReason(reason);
        if (why == null) {
            log.record(me.id(), me.email(), tenantId, ticketId, "ATTACHMENT_DENIED", null, "No reason given", ip);
            throw new HandyFlowException("Give a reason for opening this file (at least " + PlatformInboxRules.MIN_REASON + " characters)", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        }
        DeskPlatformFacade.FileContent f = desk.attachment(ticketId, attachmentId, me.fullName());
        log.record(me.id(), me.email(), tenantId, ticketId, "ATTACHMENT_DOWNLOAD", why, f.name(), ip);
        audit(me, "ATTACHMENT_DOWNLOAD", tenantId, ticketId, null, ip);
        return f;
    }

    // ── Log and grants ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AccessEntry> accessLog(UUID adminId, String adminEmail, String ip, UUID ticketId) {
        requireAccess(adminId, adminEmail, ip);
        List<AccessEntry> r = jdbc.query("SELECT id, admin_email, action, reason, detail, created_at FROM platform_inbox_access_log "
                        + "WHERE ticket_id = ? ORDER BY created_at DESC LIMIT 500",
                (rs, i) -> new AccessEntry(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getTimestamp(6).toInstant()), ticketId);
        return r == null ? List.of() : r;
    }

    @Transactional(readOnly = true)
    public List<Staff> staff(UUID adminId, String adminEmail, String ip) {
        requireAccess(adminId, adminEmail, ip);
        List<Staff> r = jdbc.query("SELECT a.id, a.email, a.full_name, a.role, g.can_view_attachments FROM admin_users a "
                        + "JOIN platform_inbox_grants g ON g.admin_user_id = a.id WHERE a.active = TRUE AND g.revoked_at IS NULL "
                        + "AND a.role IN ('SUPERADMIN','SUPPORT') ORDER BY a.full_name",
                (rs, i) -> new Staff(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5)));
        return r == null ? List.of() : r;
    }

    private Staff requireGrantManager(UUID adminId, String adminEmail, String ip) {
        Staff me = requireAccess(adminId, adminEmail, ip);
        if (!PlatformInboxRules.mayManageGrants(me.role())) {
            log.record(me.id(), me.email(), null, null, "ACCESS_DENIED", null, "Not allowed to manage inbox grants", ip);
            throw new HandyFlowException("Only a superadmin can manage inbox access", HttpStatus.FORBIDDEN, "PLATFORM_INBOX_FORBIDDEN");
        }
        return me;
    }

    @Transactional(readOnly = true)
    public List<GrantRow> grants(UUID adminId, String adminEmail, String ip) {
        requireGrantManager(adminId, adminEmail, ip);
        List<GrantRow> r = jdbc.query("SELECT a.id, a.email, a.full_name, a.role, g.can_view_attachments, g.granted_at, g.revoked_at "
                        + "FROM platform_inbox_grants g JOIN admin_users a ON a.id = g.admin_user_id ORDER BY a.full_name",
                (rs, i) -> new GrantRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5),
                        rs.getTimestamp(6).toInstant(), ts(rs.getTimestamp(7))));
        return r == null ? List.of() : r;
    }

    @Transactional
    public void grant(UUID adminId, String adminEmail, String ip, UUID target, boolean canViewAttachments) {
        Staff me = requireGrantManager(adminId, adminEmail, ip);
        Integer ok = jdbc.queryForObject("SELECT count(*) FROM admin_users WHERE id = ? AND active = TRUE AND role IN ('SUPERADMIN','SUPPORT')", Integer.class, target);
        if (ok == null || ok == 0) {
            throw new HandyFlowException("Only active SUPERADMIN or SUPPORT staff can be given inbox access", HttpStatus.BAD_REQUEST, "INVALID_ASSIGNEE");
        }
        jdbc.update("INSERT INTO platform_inbox_grants (admin_user_id, can_view_attachments, granted_by, granted_at) VALUES (?, ?, ?, NOW()) "
                + "ON CONFLICT (admin_user_id) DO UPDATE SET can_view_attachments = EXCLUDED.can_view_attachments, granted_by = EXCLUDED.granted_by, "
                + "granted_at = NOW(), revoked_at = NULL, revoked_by = NULL", target, canViewAttachments, me.id());
        log.record(me.id(), me.email(), null, null, "GRANT", null, "admin=" + target + " files=" + canViewAttachments, ip);
        audit(me, "GRANT", null, null, "{\"admin\":\"" + target + "\",\"files\":" + canViewAttachments + "}", ip);
    }

    @Transactional
    public void revoke(UUID adminId, String adminEmail, String ip, UUID target) {
        Staff me = requireGrantManager(adminId, adminEmail, ip);
        if (me.id().equals(target)) {
            throw new HandyFlowException("You cannot remove your own inbox access", HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        }
        jdbc.update("UPDATE platform_inbox_grants SET revoked_at = NOW(), revoked_by = ? WHERE admin_user_id = ? AND revoked_at IS NULL", me.id(), target);
        log.record(me.id(), me.email(), null, null, "REVOKE", null, "admin=" + target, ip);
        audit(me, "REVOKE", null, null, "{\"admin\":\"" + target + "\"}", ip);
    }
}
