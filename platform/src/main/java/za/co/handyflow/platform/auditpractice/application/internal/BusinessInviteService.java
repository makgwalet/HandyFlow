package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A business starts the link to its audit firm: it creates a one-time code, with how long access lasts, and a firm enters that code against one of its clients.
 * Creating the code is the business's consent. This service is deliberately NOT in the firm-scope scan: the code lookup crosses tenants by design
 * (the one-time code is the secret). The business statements are limited to the business's own tenant, and the firm statements to the firm's.
 */
@Service("auditPracticeBusinessInviteService")
@RequiredArgsConstructor
public class BusinessInviteService {

    public record Invite(UUID id, String status, OffsetDateTime codeExpiresAt, int accessDays, String scopeNote, OffsetDateTime createdAt) {}
    public record Created(Invite invite, String code) {}
    public record CreateBody(Integer accessDays, String scopeNote) {}
    public record Offer(String businessName, int accessDays, String scopeNote) {}

    private final JdbcTemplate jdbc;
    private final CodeAttemptGuard attempts;

    // ---- the business's side ----

    @Transactional(readOnly = true)
    public List<Invite> list(TenantId business) {
        return jdbc.query("SELECT id, status, code_expires_at, access_days, scope_note, created_at FROM ap_business_link_invites WHERE business_tenant_id = ? ORDER BY created_at DESC LIMIT 20",
                (rs, i) -> new Invite(rs.getObject(1, UUID.class), shown(rs.getString(2), rs.getObject(3, OffsetDateTime.class)), rs.getObject(3, OffsetDateTime.class), rs.getInt(4), rs.getString(5), rs.getObject(6, OffsetDateTime.class)),
                business.getValue());
    }

    /** Creates the code. It is shown once, here; only its fingerprint is kept. */
    @Transactional
    public Created create(TenantId business, CreateBody b, UUID by) {
        Integer days = b == null || b.accessDays() == null ? Integer.valueOf(ClientLinkRules.DEFAULT_ACCESS_DAYS) : b.accessDays();
        String note = b == null || b.scopeNote() == null || b.scopeNote().isBlank() ? null : b.scopeNote().trim();
        Integer open = jdbc.queryForObject("SELECT count(*) FROM ap_business_link_invites WHERE business_tenant_id = ? AND status = 'PENDING' AND code_expires_at > now()", Integer.class, business.getValue());
        bad(ClientLinkRules.businessInviteProblem(days, note, open != null && open > 0));
        // An unused code that has run out no longer blocks a new one; it is cancelled so only one is ever open.
        jdbc.update("UPDATE ap_business_link_invites SET status = 'CANCELLED', cancelled_at = now() WHERE business_tenant_id = ? AND status = 'PENDING' AND code_expires_at <= now()", business.getValue());
        String code = ClientLinkRules.newCode();
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO ap_business_link_invites (id, business_tenant_id, code_hash, code_expires_at, access_days, scope_note, created_by) VALUES (?,?,?,?,?,?,?)",
                    id, business.getValue(), ClientLinkRules.hash(code), Timestamp.from(ClientLinkRules.codeExpiry(Instant.now())), days, note, by);
        } catch (DuplicateKeyException e) {
            bad("You already have a code that has not been used. Cancel it before making another");
        }
        return new Created(list(business).stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(), code);
    }

    @Transactional
    public List<Invite> cancel(TenantId business, UUID id) {
        List<String> cur = jdbc.query("SELECT status FROM ap_business_link_invites WHERE business_tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), business.getValue(), id);
        if (cur.isEmpty()) throw new ResourceNotFoundException("LinkInvite", id.toString());
        bad(ClientLinkRules.cancelProblem(cur.get(0)));
        jdbc.update("UPDATE ap_business_link_invites SET status = 'CANCELLED', cancelled_at = now() WHERE business_tenant_id = ? AND id = ? AND status = 'PENDING'", business.getValue(), id);
        return list(business);
    }

    // ---- the firm's side ----

    /** Shows the firm which business a code is from and what it allows, before it links a client. Says nothing about why a code is refused. */
    @Transactional(readOnly = true)
    public Offer lookup(TenantId firm, UUID clientId, String code) {
        attempts.check(firm, CodeAttemptGuard.FIRM_REDEEM);
        String clientStatus = clientStatus(firm, clientId);
        Found f = find(code);
        refuse(firm, ClientLinkRules.redeemProblem(f == null ? null : f.status, f == null ? null : f.codeExpiresAt, Instant.now(), firm.getValue(), f == null ? null : f.business, clientStatus, openLink(firm, clientId)));
        return new Offer(f.businessName, f.days, f.note);
    }

    /** Makes an active link for the client, with the consent the business gave when it created the code. */
    @Transactional
    public void redeem(TenantId firm, UUID clientId, String code, UUID by) {
        attempts.check(firm, CodeAttemptGuard.FIRM_REDEEM);
        String clientStatus = clientStatus(firm, clientId);
        Found f = find(code);
        refuse(firm, ClientLinkRules.redeemProblem(f == null ? null : f.status, f == null ? null : f.codeExpiresAt, Instant.now(), firm.getValue(), f == null ? null : f.business, clientStatus, openLink(firm, clientId)));
        List<UUID> locked = jdbc.query("SELECT id FROM ap_business_link_invites WHERE id = ? AND status = 'PENDING' AND code_expires_at > now() FOR UPDATE", (rs, i) -> rs.getObject(1, UUID.class), f.id);
        if (locked.isEmpty()) bad("That code is not valid or has expired. Ask the business for a new one");
        UUID linkId = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO ap_client_links (id, tenant_id, client_id, status, code_hash, code_expires_at, business_tenant_id, consented_by, consented_at, expires_at, scope_note, created_by) VALUES (?,?,?,'ACTIVE',?,?,?,?,?,?,?,?)",
                    linkId, firm.getValue(), clientId, ClientLinkRules.hash(code), Timestamp.from(f.codeExpiresAt), f.business, f.createdBy, Timestamp.from(f.createdAt),
                    Timestamp.from(ClientLinkRules.accessEnd(Instant.now(), f.days)), f.note, by);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("This client already has a link, or this business is already linked to your firm", HttpStatus.BAD_REQUEST, "INVALID");
        }
        jdbc.update("INSERT INTO ap_client_link_events (tenant_id, link_id, action, side, by_user, note) VALUES (?,?,?,?,?,?)", firm.getValue(), linkId, "ACCEPTED", "BUSINESS", f.createdBy,
                "The business started this link and gave its consent when it made the code; the firm entered the code" + (f.note == null ? "" : ". " + f.note));
        jdbc.update("UPDATE ap_business_link_invites SET status = 'USED', used_by_tenant = ?, used_link_id = ?, used_at = now() WHERE id = ? AND status = 'PENDING'", firm.getValue(), linkId, f.id);
    }

    private record Found(UUID id, UUID business, String businessName, String status, Instant codeExpiresAt, int days, String note, UUID createdBy, Instant createdAt) {}

    private Found find(String code) {
        if (!ClientLinkRules.looksLikeCode(code)) return null;
        List<Found> r = jdbc.query("SELECT i.id, i.business_tenant_id, t.name, i.status, i.code_expires_at, i.access_days, i.scope_note, i.created_by, i.created_at FROM ap_business_link_invites i JOIN tenants t ON t.id = i.business_tenant_id WHERE i.code_hash = ?",
                (rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, OffsetDateTime.class).toInstant(), rs.getInt(6), rs.getString(7), rs.getObject(8, UUID.class), rs.getObject(9, OffsetDateTime.class).toInstant()),
                ClientLinkRules.hash(code));
        return r.isEmpty() ? null : r.get(0);
    }

    private String clientStatus(TenantId firm, UUID clientId) {
        List<String> r = jdbc.query("SELECT status FROM ap_clients WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), firm.getValue(), clientId);
        if (r.isEmpty()) throw new ResourceNotFoundException("Client", clientId.toString());
        return r.get(0);
    }

    private boolean openLink(TenantId firm, UUID clientId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_client_links WHERE tenant_id = ? AND client_id = ? AND status IN ('PENDING', 'ACTIVE')", Integer.class, firm.getValue(), clientId);
        return n != null && n > 0;
    }

    private static String shown(String status, OffsetDateTime codeExpiresAt) {
        return "PENDING".equals(status) && codeExpiresAt != null && !codeExpiresAt.toInstant().isAfter(Instant.now()) ? "EXPIRED" : status;
    }

    /** A refused code counts as a failed attempt; the count is kept even though this request is rolled back. */
    private void refuse(TenantId firm, String problem) {
        if (problem != null) attempts.failed(firm, CodeAttemptGuard.FIRM_REDEEM);
        bad(problem);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
