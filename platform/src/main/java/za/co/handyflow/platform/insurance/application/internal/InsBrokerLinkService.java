package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurance.domain.model.BrokerLinkRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Issuing, listing and switching off a broker's private links. The secret is shown once, when the link is made, and never stored. */
@Service
@RequiredArgsConstructor
public class InsBrokerLinkService {

    public record LinkRequest(String label, String brokerEmail, Integer days, boolean canWrite, UUID legalEntityId) {}
    public record LinkRow(UUID id, String label, String brokerEmail, boolean canWrite, UUID legalEntityId, String legalEntityName, String state, Instant expiresAt,
                          Instant lastUsedAt, int useCount, String createdName, Instant createdAt) {}
    /** {@code path} is the page address, to be put after the web address. Shown once. */
    public record Issued(LinkRow link, String path) {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String SELECT = """
            SELECT l.id, l.label, l.broker_email, l.can_write, l.legal_entity_id, e.legal_name, l.expires_at, l.revoked_at, l.last_used_at, l.use_count, l.created_name, l.created_at
            FROM ins_broker_links l LEFT JOIN legal_entities e ON e.id = l.legal_entity_id AND e.tenant_id = l.tenant_id WHERE l.tenant_id = ?
            """;

    private final JdbcTemplate jdbc;
    private final InsAccess access;

    private static LinkRow map(java.sql.ResultSet rs) throws java.sql.SQLException {
        Instant exp = rs.getTimestamp("expires_at").toInstant();
        java.sql.Timestamp rev = rs.getTimestamp("revoked_at"), used = rs.getTimestamp("last_used_at");
        return new LinkRow(rs.getObject("id", UUID.class), rs.getString("label"), rs.getString("broker_email"), rs.getBoolean("can_write"), rs.getObject("legal_entity_id", UUID.class),
                rs.getString("legal_name"), BrokerLinkRules.state(exp, rev == null ? null : rev.toInstant(), Instant.now()), exp, used == null ? null : used.toInstant(),
                rs.getInt("use_count"), rs.getString("created_name"), rs.getTimestamp("created_at").toInstant());
    }

    @Transactional(readOnly = true)
    public List<LinkRow> list(TenantId t) {
        return jdbc.query(SELECT + " ORDER BY l.created_at DESC LIMIT 200", (rs, n) -> map(rs), t.getValue());
    }

    @Transactional
    public Issued create(TenantId t, LinkRequest r) {
        String problem = BrokerLinkRules.problem(r.label(), r.brokerEmail(), r.days());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INSURANCE_BROKER_LINK_INVALID");
        if (r.legalEntityId() != null) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM legal_entities WHERE tenant_id = ? AND id = ?", Integer.class, t.getValue(), r.legalEntityId());
            if (n == null || n == 0) throw new HandyFlowException("That entity does not exist", HttpStatus.BAD_REQUEST, "INSURANCE_ENTITY_INVALID");
        }
        // someone limited to some entities cannot hand out a wider view than their own
        if (!access.entities(t).isEmpty()) access.requireCanUseEntity(t, r.legalEntityId());
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        StringBuilder token = new StringBuilder();
        for (byte b : raw) token.append(String.format("%02x", b));
        UUID id = UUID.randomUUID();
        UUID by = null; String byName = null;
        try { if (TenantContext.hasTenant()) { by = TenantContext.getCurrentUserId(); byName = TenantContext.getCurrentUserName(); } } catch (RuntimeException ignored) { /* system */ }
        jdbc.update("INSERT INTO ins_broker_links (id, tenant_id, label, broker_email, token_hash, can_write, legal_entity_id, expires_at, created_by, created_name) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), r.label().trim(), r.brokerEmail() == null || r.brokerEmail().isBlank() ? null : r.brokerEmail().trim(), BrokerLinkRules.hash(token.toString()), r.canWrite(), r.legalEntityId(),
                java.sql.Timestamp.from(Instant.now().plus(Duration.ofDays(r.days()))), by, byName);
        return new Issued(one(t, id), "/insurance-broker/" + token);
    }

    @Transactional
    public LinkRow revoke(TenantId t, UUID id) {
        one(t, id);
        jdbc.update("UPDATE ins_broker_links SET revoked_at = COALESCE(revoked_at, now()) WHERE tenant_id = ? AND id = ?", t.getValue(), id);
        return one(t, id);
    }

    private LinkRow one(TenantId t, UUID id) {
        LinkRow r = jdbc.query(SELECT + " AND l.id = ?", rs -> rs.next() ? map(rs) : null, t.getValue(), id);
        if (r == null) throw new ResourceNotFoundException("InsBrokerLink", id.toString());
        return r;
    }
}
