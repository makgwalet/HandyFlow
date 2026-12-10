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

/** The firm's side of linking a client to the client's own business: create a one-time code, cancel it, or end a link. Every query is limited to the firm. */
@Service("auditPracticeClientLinkService")
@RequiredArgsConstructor
public class ClientLinkService {

    public record Link(UUID id, String status, OffsetDateTime codeExpiresAt, OffsetDateTime consentedAt, OffsetDateTime expiresAt, String scopeNote,
                       OffsetDateTime endedAt, String endedBySide, String endedReason, OffsetDateTime createdAt) {}
    public record Invite(Link link, String code) {}
    public record Ended(UUID id) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Link> links(TenantId t, UUID clientId) {
        client(t, clientId);
        Instant now = Instant.now();
        return jdbc.query("SELECT id, status, code_expires_at, consented_at, expires_at, scope_note, ended_at, ended_by_side, ended_reason, created_at FROM ap_client_links WHERE tenant_id = ? AND client_id = ? ORDER BY created_at DESC",
                (rs, i) -> {
                    OffsetDateTime exp = rs.getObject(5, OffsetDateTime.class);
                    String st = ClientLinkRules.effective(rs.getString(2), exp == null ? null : exp.toInstant(), now);
                    return new Link(rs.getObject(1, UUID.class), st, rs.getObject(3, OffsetDateTime.class), rs.getObject(4, OffsetDateTime.class), exp, rs.getString(6),
                            rs.getObject(7, OffsetDateTime.class), rs.getString(8), rs.getString(9), rs.getObject(10, OffsetDateTime.class));
                }, t.getValue(), clientId);
    }

    /** Creates a pending link with a one-time code. The code is shown once, here; only its fingerprint is kept. */
    @Transactional
    public Invite invite(TenantId t, UUID clientId, UUID by) {
        String clientStatus = client(t, clientId);
        Integer open = jdbc.queryForObject("SELECT count(*) FROM ap_client_links WHERE tenant_id = ? AND client_id = ? AND status IN ('PENDING', 'ACTIVE')", Integer.class, t.getValue(), clientId);
        bad(ClientLinkRules.inviteProblem(clientStatus, open != null && open > 0));
        String code = ClientLinkRules.newCode();
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO ap_client_links (id, tenant_id, client_id, code_hash, code_expires_at, created_by) VALUES (?,?,?,?,?,?)",
                    id, t.getValue(), clientId, ClientLinkRules.hash(code), Timestamp.from(ClientLinkRules.codeExpiry(Instant.now())), by);
        } catch (DuplicateKeyException e) {
            bad("This client already has a link or an unused code. End or cancel it first");
        }
        event(t, id, "INVITED", "FIRM", by, null);
        return new Invite(links(t, clientId).stream().filter(l -> l.id().equals(id)).findFirst().orElseThrow(), code);
    }

    @Transactional
    public List<Link> cancel(TenantId t, UUID clientId, UUID linkId, UUID by) {
        client(t, clientId);
        bad(ClientLinkRules.cancelProblem(status(t, clientId, linkId)));
        jdbc.update("UPDATE ap_client_links SET status = 'ENDED', ended_at = now(), ended_by = ?, ended_by_side = 'FIRM', ended_reason = 'Code cancelled before use' WHERE tenant_id = ? AND client_id = ? AND id = ? AND status = 'PENDING'",
                by, t.getValue(), clientId, linkId);
        event(t, linkId, "CANCELLED", "FIRM", by, null);
        return links(t, clientId);
    }

    @Transactional
    public List<Link> end(TenantId t, UUID clientId, UUID linkId, String reason, UUID by) {
        client(t, clientId);
        bad(ClientLinkRules.endProblem(status(t, clientId, linkId), reason));
        jdbc.update("UPDATE ap_client_links SET status = 'ENDED', ended_at = now(), ended_by = ?, ended_by_side = 'FIRM', ended_reason = ? WHERE tenant_id = ? AND client_id = ? AND id = ? AND status = 'ACTIVE'",
                by, reason.trim(), t.getValue(), clientId, linkId);
        event(t, linkId, "ENDED", "FIRM", by, reason.trim());
        return links(t, clientId);
    }

    // ---- helpers ----

    private void event(TenantId t, UUID linkId, String action, String side, UUID by, String note) {
        jdbc.update("INSERT INTO ap_client_link_events (tenant_id, link_id, action, side, by_user, note) VALUES (?,?,?,?,?,?)", t.getValue(), linkId, action, side, by, note);
    }

    private String client(TenantId t, UUID clientId) {
        List<String> s = jdbc.query("SELECT status FROM ap_clients WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), clientId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Client", clientId.toString());
        return s.get(0);
    }

    private String status(TenantId t, UUID clientId, UUID linkId) {
        List<String> s = jdbc.query("SELECT status FROM ap_client_links WHERE tenant_id = ? AND client_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), clientId, linkId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Link", linkId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
