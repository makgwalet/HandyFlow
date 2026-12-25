package za.co.handyflow.platform.paymentevents.application.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.paymentevents.domain.rules.PaymentEventRules;
import za.co.handyflow.platform.shared.FieldEncryptionService;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The shared intake for payment notifications from any provider (patch 1013, part 1). It proves a call is genuine, keeps a redacted copy and
 * recognises a repeat. It does not act on the event: nothing is matched, paid, refunded or posted here. Only PaymentEventPublicController calls it, and that is off by default.
 *
 * <p>The company is found from the endpoint token in the address, never from anything in the body. A call that is not genuine is not kept
 * (only counted on its endpoint), so an outsider cannot fill the table. The body and the secret are never logged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEventIntakeService {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final FieldEncryptionService encryption;

    public enum Result { STORED, DUPLICATE, CONTRADICTORY, REJECTED, UNKNOWN_ENDPOINT, UNREADABLE }
    public record Received(Result result, UUID eventId) {}

    private record Endpoint(UUID id, UUID tenantId, String provider, String secretEnc, String scheme, String signatureHeader, String timestampHeader,
                            String eventIdPath, String typePath, String referencePath) {}

    @Transactional
    public Received receive(String token, Map<String, String> headers, String rawBody, Instant now) {
        if (!PaymentEventRules.validToken(token)) return new Received(Result.UNKNOWN_ENDPOINT, null);
        var found = jdbc.query("""
                SELECT id, tenant_id, provider, secret_enc, scheme, signature_header, timestamp_header, event_id_path, type_path, reference_path
                  FROM payment_event_endpoints WHERE token_hash = ? AND status = 'ACTIVE'""",
                (rs, i) -> new Endpoint(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10)),
                PaymentEventRules.sha256Hex(token));
        if (found.isEmpty()) return new Received(Result.UNKNOWN_ENDPOINT, null);
        Endpoint e = found.get(0);

        PaymentEventRules.Check check = PaymentEventRules.verify(e.scheme(), encryption.decrypt(e.secretEnc()),
                header(headers, e.signatureHeader()), e.timestampHeader() == null ? null : header(headers, e.timestampHeader()), rawBody, now.getEpochSecond());
        if (check != PaymentEventRules.Check.OK) {
            jdbc.update("UPDATE payment_event_endpoints SET rejected_count = rejected_count + 1, last_rejected_at = ? WHERE id = ?", java.sql.Timestamp.from(now), e.id());
            log.warn("[PaymentEvents] Refused a call tenant={} endpoint={} reason={}", e.tenantId(), e.id(), check);
            return new Received(Result.REJECTED, null);
        }

        String eventId, type, reference;
        try {
            JsonNode root = JSON.readTree(rawBody);
            eventId = text(root, e.eventIdPath());
            type = e.typePath() == null ? null : text(root, e.typePath());
            reference = e.referencePath() == null ? null : text(root, e.referencePath());
        } catch (java.io.IOException | RuntimeException ex) {
            return unreadable(e, now);
        }
        if (!PaymentEventRules.validEventId(eventId)) return unreadable(e, now);
        if (type != null && type.length() > 100) type = type.substring(0, 100);
        if (reference != null && !PaymentEventRules.validReference(reference)) reference = null;

        String hash = PaymentEventRules.sha256Hex(rawBody);
        UUID id = UUID.randomUUID();
        int inserted = jdbc.update("""
                INSERT INTO payment_events (id, tenant_id, endpoint_id, provider, provider_event_id, event_type, payment_reference, body_sha256, redacted_body, received_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (tenant_id, provider, provider_event_id) DO NOTHING""",
                id, e.tenantId(), e.id(), e.provider(), eventId, type, reference, hash, PaymentEventRules.redact(rawBody), java.sql.Timestamp.from(now));
        jdbc.update("UPDATE payment_event_endpoints SET last_received_at = ? WHERE id = ?", java.sql.Timestamp.from(now), e.id());
        if (inserted == 1) return new Received(Result.STORED, id);

        Map<String, Object> kept = jdbc.queryForMap("SELECT id, body_sha256 FROM payment_events WHERE tenant_id = ? AND provider = ? AND provider_event_id = ? FOR UPDATE",
                e.tenantId(), e.provider(), eventId);
        UUID keptId = (UUID) kept.get("id");
        if (PaymentEventRules.repeat(String.valueOf(kept.get("body_sha256")).strip(), hash) == PaymentEventRules.Repeat.DUPLICATE) return new Received(Result.DUPLICATE, keptId);
        jdbc.update("UPDATE payment_events SET handling = 'CONTRADICTORY', conflict_count = conflict_count + 1, last_conflict_sha256 = ? WHERE id = ?", hash, keptId);
        log.warn("[PaymentEvents] Same event id, different body tenant={} endpoint={} event={}", e.tenantId(), e.id(), keptId);
        return new Received(Result.CONTRADICTORY, keptId);
    }

    private Received unreadable(Endpoint e, Instant now) {
        jdbc.update("UPDATE payment_event_endpoints SET rejected_count = rejected_count + 1, last_rejected_at = ? WHERE id = ?", java.sql.Timestamp.from(now), e.id());
        log.warn("[PaymentEvents] A genuine call could not be read tenant={} endpoint={}", e.tenantId(), e.id());
        return new Received(Result.UNREADABLE, null);
    }

    private static String header(Map<String, String> headers, String name) {
        if (headers == null || name == null) return null;
        for (Map.Entry<String, String> h : headers.entrySet()) if (h.getKey() != null && h.getKey().equalsIgnoreCase(name)) return h.getValue();
        return null;
    }

    /** The text at a dotted path, or null when it is missing or not a single value. */
    static String text(JsonNode root, String path) {
        JsonNode n = root;
        for (String part : path.split("\\.")) { n = n == null ? null : n.get(part); }
        return n == null || !n.isValueNode() || n.isNull() ? null : n.asText();
    }
}
