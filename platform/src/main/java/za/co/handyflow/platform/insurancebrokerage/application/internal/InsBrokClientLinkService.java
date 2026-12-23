package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokClientLinkRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Making, listing and switching off a client's private links. The secret is shown once, when the link is made, and never stored. */
@Service
@RequiredArgsConstructor
public class InsBrokClientLinkService {

    public record LinkRow(UUID id, UUID clientId, String label, boolean showFees, String state, Instant expiresAt, Instant lastUsedAt, int useCount, String createdName, Instant createdAt) {}
    /** {@code path} is the page address, to be put after the web address. Shown once. */
    public record Issued(LinkRow link, String path) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String SELECT = "SELECT id, client_id, label, show_fees, expires_at, revoked_at, last_used_at, use_count, created_name, created_at FROM insbrok_client_links WHERE tenant_id = ?";

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    private static LinkRow map(java.sql.ResultSet rs) throws java.sql.SQLException {
        Instant exp = rs.getTimestamp("expires_at").toInstant();
        Timestamp rev = rs.getTimestamp("revoked_at"), used = rs.getTimestamp("last_used_at");
        return new LinkRow(rs.getObject("id", UUID.class), rs.getObject("client_id", UUID.class), rs.getString("label"), rs.getBoolean("show_fees"),
                InsBrokClientLinkRules.state(exp, rev == null ? null : rev.toInstant(), Instant.now()), exp, used == null ? null : used.toInstant(),
                rs.getInt("use_count"), rs.getString("created_name"), rs.getTimestamp("created_at").toInstant());
    }

    @Transactional(readOnly = true)
    public List<LinkRow> list(TenantId tenantId, UUID clientId) {
        access.requireClient(tenantId, clientId);
        return jdbc.query(SELECT + " AND client_id = ? ORDER BY created_at DESC LIMIT 100", (rs, n) -> map(rs), tenantId.getValue(), clientId);
    }

    @Transactional
    public Issued create(TenantId tenantId, UUID clientId, String label, Integer days, boolean showFees) {
        access.requireClient(tenantId, clientId);
        String problem = InsBrokClientLinkRules.problem(label, days);
        if (problem != null) throw new IllegalArgumentException(problem);
        Boolean active = jdbc.query("SELECT active FROM insbrok_clients WHERE tenant_id = ? AND id = ?", rs -> rs.next() ? rs.getBoolean(1) : null, tenantId.getValue(), clientId);
        if (active == null) throw new ResourceNotFoundException("InsBrokClient", clientId.toString());
        if (!active) throw new IllegalStateException("This client is not active, so it cannot have a link.");
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        StringBuilder token = new StringBuilder();
        for (byte b : raw) token.append(String.format("%02x", b));
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_client_links (id, tenant_id, client_id, label, token_hash, expires_at, created_by, created_name, show_fees) VALUES (?,?,?,?,?,?,?,?,?)",
                id, tenantId.getValue(), clientId, label == null || label.isBlank() ? null : label.trim(), InsBrokClientLinkRules.hash(token.toString()),
                Timestamp.from(Instant.now().plus(Duration.ofDays(days))), InsBrokAccessService.currentUser(), currentName(), showFees);
        history.record(tenantId, "CLIENT", clientId, "PORTAL_LINK_CREATED", "Client portal link created, valid " + days + " days" + (showFees ? ", fees shown" : ""));
        return new Issued(one(tenantId, id), "/brokerage-client/" + token);
    }

    @Transactional
    public LinkRow revoke(TenantId tenantId, UUID linkId) {
        LinkRow row = one(tenantId, linkId);
        access.requireClient(tenantId, row.clientId());
        jdbc.update("UPDATE insbrok_client_links SET revoked_at = COALESCE(revoked_at, now()) WHERE tenant_id = ? AND id = ?", tenantId.getValue(), linkId);
        history.record(tenantId, "CLIENT", row.clientId(), "PORTAL_LINK_REVOKED", "Client portal link switched off");
        return one(tenantId, linkId);
    }

    private LinkRow one(TenantId tenantId, UUID id) {
        LinkRow r = jdbc.query(SELECT + " AND id = ?", rs -> rs.next() ? map(rs) : null, tenantId.getValue(), id);
        if (r == null) throw new ResourceNotFoundException("InsBrokClientLink", id.toString());
        return r;
    }

    private static String currentName() {
        try { return za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException e) { return null; }
    }
}
