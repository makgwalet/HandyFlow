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
 * The business's side of a client link: look up a code, accept it, list the firms linked, end a link.
 * This service is deliberately NOT in the firm-scope scan: the code lookup crosses firms by design (the one-time code is the secret), and every other statement is limited to the business's own tenant.
 */
@Service("auditPracticeBusinessLinkService")
@RequiredArgsConstructor
public class BusinessLinkService {

    public record Pending(String firmName, String clientName) {}
    public record Row(UUID id, String firmName, String clientName, String status, OffsetDateTime consentedAt, OffsetDateTime expiresAt, String scopeNote, OffsetDateTime endedAt, String endedBySide, String endedReason, int views, OffsetDateTime lastViewedAt, boolean releasesAllowed, boolean requestsAllowed) {}
    public record AcceptBody(String code, Integer accessDays, String scopeNote) {}

    private final JdbcTemplate jdbc;
    private final CodeAttemptGuard attempts;

    /** Shows which firm and client a code is for, so the business can see who is asking before it accepts. Says nothing about why a code is refused. */
    @Transactional(readOnly = true)
    public Pending lookup(TenantId business, String code) {
        attempts.check(business, CodeAttemptGuard.BUSINESS_ACCEPT);
        Found f = find(code);
        refuse(business, ClientLinkRules.acceptProblem(f == null ? null : f.status, f == null ? null : f.codeExpiresAt, Instant.now(), f == null ? null : f.firmTenant, business.getValue()));
        return new Pending(f.firmName, f.clientName);
    }

    @Transactional
    public List<Row> accept(TenantId business, AcceptBody b, UUID by) {
        attempts.check(business, CodeAttemptGuard.BUSINESS_ACCEPT);
        if (b == null || !ClientLinkRules.looksLikeCode(b.code())) refuse(business, "That code is not valid or has expired. Ask the firm for a new one");
        bad(ClientLinkRules.daysProblem(b.accessDays()));
        Found f = find(b.code());
        refuse(business, ClientLinkRules.acceptProblem(f == null ? null : f.status, f == null ? null : f.codeExpiresAt, Instant.now(), f == null ? null : f.firmTenant, business.getValue()));
        String note = b.scopeNote() == null || b.scopeNote().isBlank() ? null : b.scopeNote().trim();
        if (note != null && note.length() > 2000) bad("The scope note is too long (2 000 characters at most)");
        int n;
        try {
            n = jdbc.update("UPDATE ap_client_links SET status = 'ACTIVE', business_tenant_id = ?, consented_by = ?, consented_at = now(), expires_at = ?, scope_note = ? WHERE id = ? AND status = 'PENDING' AND code_expires_at > now()",
                    business.getValue(), by, Timestamp.from(ClientLinkRules.accessEnd(Instant.now(), b.accessDays())), note, f.id);
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("Your business is already linked to this firm", HttpStatus.BAD_REQUEST, "INVALID");
        }
        if (n == 0) bad("That code is not valid or has expired. Ask the firm for a new one");
        jdbc.update("INSERT INTO ap_client_link_events (tenant_id, link_id, action, side, by_user, note) VALUES (?,?,?,?,?,?)", f.firmTenant, f.id, "ACCEPTED", "BUSINESS", by, note);
        return list(business);
    }

    @Transactional(readOnly = true)
    public List<Row> list(TenantId business) {
        Instant now = Instant.now();
        return jdbc.query("SELECT l.id, f.name, c.name, l.status, l.consented_at, l.expires_at, l.scope_note, l.ended_at, l.ended_by_side, l.ended_reason, "
                        + "(SELECT count(*) FROM ap_client_link_events v WHERE v.tenant_id = l.tenant_id AND v.link_id = l.id AND v.action = 'VIEWED'), "
                        + "(SELECT max(v.at) FROM ap_client_link_events v WHERE v.tenant_id = l.tenant_id AND v.link_id = l.id AND v.action = 'VIEWED'), l.releases_allowed, l.requests_allowed "
                        + "FROM ap_client_links l JOIN ap_firms f ON f.tenant_id = l.tenant_id JOIN ap_clients c ON c.id = l.client_id AND c.tenant_id = l.tenant_id "
                        + "WHERE l.business_tenant_id = ? ORDER BY l.consented_at DESC",
                (rs, i) -> {
                    OffsetDateTime exp = rs.getObject(6, OffsetDateTime.class);
                    return new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), ClientLinkRules.effective(rs.getString(4), exp == null ? null : exp.toInstant(), now),
                            rs.getObject(5, OffsetDateTime.class), exp, rs.getString(7), rs.getObject(8, OffsetDateTime.class), rs.getString(9), rs.getString(10), rs.getInt(11), rs.getObject(12, OffsetDateTime.class), rs.getBoolean(13), rs.getBoolean(14));
                }, business.getValue());
    }

    @Transactional
    public List<Row> end(TenantId business, UUID id, String reason, UUID by) {
        List<Object[]> cur = jdbc.query("SELECT status, tenant_id FROM ap_client_links WHERE business_tenant_id = ? AND id = ?", (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class)}, business.getValue(), id);
        if (cur.isEmpty()) throw new ResourceNotFoundException("Link", id.toString());
        bad(ClientLinkRules.endProblem((String) cur.get(0)[0], reason));
        jdbc.update("UPDATE ap_client_links SET status = 'ENDED', ended_at = now(), ended_by = ?, ended_by_side = 'BUSINESS', ended_reason = ? WHERE business_tenant_id = ? AND id = ? AND status = 'ACTIVE'", by, reason.trim(), business.getValue(), id);
        jdbc.update("INSERT INTO ap_client_link_events (tenant_id, link_id, action, side, by_user, note) VALUES (?,?,?,?,?,?)", cur.get(0)[1], id, "ENDED", "BUSINESS", by, reason.trim());
        return list(business);
    }

    private record Found(UUID id, UUID firmTenant, String firmName, String clientName, String status, Instant codeExpiresAt) {}

    private Found find(String code) {
        if (!ClientLinkRules.looksLikeCode(code)) return null;
        List<Found> r = jdbc.query("SELECT l.id, l.tenant_id, f.name, c.name, l.status, l.code_expires_at FROM ap_client_links l JOIN ap_firms f ON f.tenant_id = l.tenant_id JOIN ap_clients c ON c.id = l.client_id AND c.tenant_id = l.tenant_id WHERE l.code_hash = ?",
                (rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, OffsetDateTime.class).toInstant()), ClientLinkRules.hash(code));
        return r.isEmpty() ? null : r.get(0);
    }

    private void refuse(TenantId business, String problem) {
        if (problem != null) attempts.failed(business, CodeAttemptGuard.BUSINESS_ACCEPT);
        bad(problem);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
