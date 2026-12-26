package za.co.handyflow.platform.paymentevents.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.paymentevents.PaymentEventMatcher;
import za.co.handyflow.platform.paymentevents.domain.rules.PaymentEventRules;
import za.co.handyflow.platform.shared.FieldEncryptionService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Managing payment-event endpoints and the received-events queue for one company (patch 1014, part 2). The token and the signing secret are made
 * here, handed back once and never stored in the clear (the token as its hash, the secret encrypted) or logged. Closing an event records that a person
 * dealt with it by hand; nothing here pays, refunds or posts. Every query is for one company.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEventAdminService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final FieldEncryptionService encryption;
    private final PaymentEventMatchService matching;
    private final ObjectProvider<PaymentEventMatcher> matchers;

    public record Settings(String provider, String label, String scheme, String signatureHeader, String timestampHeader, String eventIdPath, String typePath, String referencePath) {}
    public record EndpointView(UUID id, String provider, String label, String tokenPrefix, String scheme, String signatureHeader, String timestampHeader,
                               String eventIdPath, String typePath, String referencePath, String status, Instant createdAt, UUID createdBy, Instant revokedAt,
                               Instant lastReceivedAt, int rejectedCount, Instant lastRejectedAt, Instant approvedAt, boolean newSecretWaiting, UUID newSecretAskedBy,
                               String statusPath, String amountPath, boolean amountInCents, String paidValues, String failedValues, String refundValues) {}
    /** The token and the secret appear here and nowhere else, once. */
    public record Created(EndpointView endpoint, String callbackToken, String signingSecret) {}
    public record EventRow(UUID id, UUID endpointId, String provider, String providerEventId, String eventType, String paymentReference, String bodySha256,
                           Instant receivedAt, String handling, int conflictCount, UUID handledBy, Instant handledAt, String handledNote,
                           String matchedModule, String matchNote, Instant bodyClearedAt) {}
    public record EventDetail(EventRow event, String redactedBody, String lastConflictSha256, PaymentEventRules.Proposal proposal) {}
    public record Mapping(String statusPath, String amountPath, boolean amountInCents, String paidValues, String failedValues, String refundValues) {}

    private static final String ENDPOINT_COLUMNS = "id, provider, label, token_prefix, scheme, signature_header, timestamp_header, event_id_path, type_path, reference_path, "
            + "status, created_at, created_by, revoked_at, last_received_at, rejected_count, last_rejected_at, approved_at, (pending_secret_enc IS NOT NULL) AS new_secret_waiting, rotation_requested_by, "
            + "status_path, amount_path, amount_in_cents, paid_values, failed_values, refund_values";
    private static Instant ts(java.sql.Timestamp t) { return t == null ? null : t.toInstant(); }
    private static EndpointView endpoint(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new EndpointView(rs.getObject("id", UUID.class), rs.getString("provider"), rs.getString("label"), rs.getString("token_prefix"), rs.getString("scheme"),
                rs.getString("signature_header"), rs.getString("timestamp_header"), rs.getString("event_id_path"), rs.getString("type_path"), rs.getString("reference_path"),
                rs.getString("status"), ts(rs.getTimestamp("created_at")), rs.getObject("created_by", UUID.class), ts(rs.getTimestamp("revoked_at")),
                ts(rs.getTimestamp("last_received_at")), rs.getInt("rejected_count"), ts(rs.getTimestamp("last_rejected_at")), ts(rs.getTimestamp("approved_at")),
                rs.getBoolean("new_secret_waiting"), rs.getObject("rotation_requested_by", UUID.class),
                rs.getString("status_path"), rs.getString("amount_path"), rs.getBoolean("amount_in_cents"), rs.getString("paid_values"), rs.getString("failed_values"), rs.getString("refund_values"));
    }
    private static final String EVENT_COLUMNS = "id, endpoint_id, provider, provider_event_id, event_type, payment_reference, body_sha256, received_at, handling, "
            + "conflict_count, handled_by, handled_at, handled_note, matched_module, match_note, body_cleared_at";
    private static EventRow event(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new EventRow(rs.getObject("id", UUID.class), rs.getObject("endpoint_id", UUID.class), rs.getString("provider"), rs.getString("provider_event_id"),
                rs.getString("event_type"), rs.getString("payment_reference"), rs.getString("body_sha256").strip(), ts(rs.getTimestamp("received_at")), rs.getString("handling"),
                rs.getInt("conflict_count"), rs.getObject("handled_by", UUID.class), ts(rs.getTimestamp("handled_at")), rs.getString("handled_note"),
                rs.getString("matched_module"), rs.getString("match_note"), ts(rs.getTimestamp("body_cleared_at")));
    }

    private void audit(UUID tenant, UUID actor, String action, UUID itemId, String json) {
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, 'PAYMENT_EVENT', ?, ?::jsonb)",
                tenant, actor, action, itemId, json);
    }

    private static UUID need(UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this cannot be recorded.");
        return actor;
    }

    @Transactional(readOnly = true)
    public List<EndpointView> endpoints(TenantId tenantId) {
        return jdbc.query("SELECT " + ENDPOINT_COLUMNS + " FROM payment_event_endpoints WHERE tenant_id = ? ORDER BY status, created_at DESC", (rs, i) -> endpoint(rs), tenantId.getValue());
    }

    @Transactional
    public Created create(TenantId tenantId, UUID actor, Settings s) {
        need(actor);
        UUID t = tenantId.getValue();
        String problem = PaymentEventRules.endpointProblem(s.provider(), s.label(), s.scheme(), s.signatureHeader(), s.timestampHeader(), s.eventIdPath(), s.typePath(), s.referencePath());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "PAYMENT_ENDPOINT_INVALID");
        Integer active = jdbc.queryForObject("SELECT count(*) FROM payment_event_endpoints WHERE tenant_id = ? AND status IN ('ACTIVE', 'PENDING_APPROVAL')", Integer.class, t);
        if (active != null && active >= PaymentEventRules.MAX_ACTIVE_ENDPOINTS)
            throw new HandyFlowException("A company can have at most " + PaymentEventRules.MAX_ACTIVE_ENDPOINTS + " active endpoints. Revoke one first.", HttpStatus.CONFLICT, "PAYMENT_ENDPOINT_LIMIT");
        String token = PaymentEventRules.newToken(RANDOM), secret = PaymentEventRules.newSecret(RANDOM);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payment_event_endpoints (id, tenant_id, provider, label, token_hash, token_prefix, secret_enc, scheme, signature_header, timestamp_header,
                                                     event_id_path, type_path, reference_path, created_by, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING_APPROVAL')""",
                id, t, s.provider(), s.label().strip(), PaymentEventRules.sha256Hex(token), token.substring(0, 12), encryption.encrypt(secret), s.scheme(), s.signatureHeader().strip(),
                PaymentEventRules.blankToNull(s.timestampHeader()), s.eventIdPath().strip(), PaymentEventRules.blankToNull(s.typePath()), PaymentEventRules.blankToNull(s.referencePath()), actor);
        audit(t, actor, "PAYMENT_ENDPOINT_CREATED", id, "{\"provider\":\"" + s.provider() + "\",\"scheme\":\"" + s.scheme() + "\"}");
        log.info("[PaymentEvents] PAYMENT_ENDPOINT_CREATED tenant={} by={} endpoint={}", t, actor, id);
        return new Created(one(t, id), token, secret);
    }

    private EndpointView one(UUID t, UUID id) {
        List<EndpointView> r = jdbc.query("SELECT " + ENDPOINT_COLUMNS + " FROM payment_event_endpoints WHERE id = ? AND tenant_id = ?", (rs, i) -> endpoint(rs), id, t);
        if (r.isEmpty()) throw new HandyFlowException("That endpoint was not found.", HttpStatus.NOT_FOUND, "PAYMENT_ENDPOINT_NOT_FOUND");
        return r.get(0);
    }

    /**
     * Asks for a new signing secret. It is returned once but does not work until a second person approves it; the old secret keeps working until then.
     * Only one request can wait at a time.
     */
    @Transactional
    public Created rotateSecret(TenantId tenantId, UUID id, UUID actor) {
        need(actor);
        UUID t = tenantId.getValue();
        EndpointView e = one(t, id);
        if (!"ACTIVE".equals(e.status())) throw new HandyFlowException("Only an active endpoint can have its secret replaced.", HttpStatus.CONFLICT, "PAYMENT_ENDPOINT_STATE");
        if (e.newSecretWaiting()) throw new HandyFlowException("A new secret is already waiting for approval. Revoke the endpoint or have it approved first.", HttpStatus.CONFLICT, "PAYMENT_ENDPOINT_STATE");
        String secret = PaymentEventRules.newSecret(RANDOM);
        int n = jdbc.update("UPDATE payment_event_endpoints SET pending_secret_enc = ?, rotation_requested_by = ?, rotation_requested_at = now() WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE' AND pending_secret_enc IS NULL",
                encryption.encrypt(secret), actor, id, t);
        if (n == 0) throw new HandyFlowException("A new secret is already waiting for approval.", HttpStatus.CONFLICT, "PAYMENT_ENDPOINT_STATE");
        audit(t, actor, "PAYMENT_ENDPOINT_SECRET_REQUESTED", id, "{}");
        log.info("[PaymentEvents] PAYMENT_ENDPOINT_SECRET_REQUESTED tenant={} by={} endpoint={}", t, actor, id);
        return new Created(one(t, id), null, secret);
    }

    /** A second person approves a new endpoint, or a new secret that someone else asked for. Not the person who asked. */
    @Transactional
    public EndpointView approve(TenantId tenantId, UUID id, UUID approver) {
        need(approver);
        UUID t = tenantId.getValue();
        List<Object[]> r = jdbc.query("SELECT status, created_by, rotation_requested_by, pending_secret_enc IS NOT NULL FROM payment_event_endpoints WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, i) -> new Object[]{rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBoolean(4)}, id, t);
        if (r.isEmpty()) throw new HandyFlowException("That endpoint was not found.", HttpStatus.NOT_FOUND, "PAYMENT_ENDPOINT_NOT_FOUND");
        String status = (String) r.get(0)[0];
        boolean secretWaiting = (Boolean) r.get(0)[3];
        if (PaymentEventRules.PENDING.equals(status)) {
            String problem = PaymentEventRules.approvalProblem((UUID) r.get(0)[1], approver);
            if (problem != null) throw new HandyFlowException(problem, HttpStatus.FORBIDDEN, "PAYMENT_ENDPOINT_SECOND_PERSON");
            jdbc.update("UPDATE payment_event_endpoints SET status = 'ACTIVE', approved_by = ?, approved_at = now() WHERE id = ? AND tenant_id = ? AND status = 'PENDING_APPROVAL'", approver, id, t);
            audit(t, approver, "PAYMENT_ENDPOINT_APPROVED", id, "{}");
        } else if ("ACTIVE".equals(status) && secretWaiting) {
            String problem = PaymentEventRules.approvalProblem((UUID) r.get(0)[2], approver);
            if (problem != null) throw new HandyFlowException(problem, HttpStatus.FORBIDDEN, "PAYMENT_ENDPOINT_SECOND_PERSON");
            jdbc.update("UPDATE payment_event_endpoints SET secret_enc = pending_secret_enc, pending_secret_enc = NULL, rotation_requested_by = NULL, rotation_requested_at = NULL WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE' AND pending_secret_enc IS NOT NULL", id, t);
            audit(t, approver, "PAYMENT_ENDPOINT_SECRET_APPROVED", id, "{}");
        } else {
            throw new HandyFlowException("Nothing is waiting for approval on this endpoint.", HttpStatus.CONFLICT, "PAYMENT_ENDPOINT_STATE");
        }
        log.info("[PaymentEvents] PAYMENT_ENDPOINT_APPROVED tenant={} by={} endpoint={}", t, approver, id);
        return one(t, id);
    }

    @Transactional
    public EndpointView revoke(TenantId tenantId, UUID id, UUID actor) {
        need(actor);
        UUID t = tenantId.getValue();
        EndpointView e = one(t, id);
        if ("REVOKED".equals(e.status())) throw new HandyFlowException("This endpoint is already revoked.", HttpStatus.CONFLICT, "PAYMENT_ENDPOINT_STATE");
        jdbc.update("UPDATE payment_event_endpoints SET status = 'REVOKED', revoked_by = ?, revoked_at = now(), pending_secret_enc = NULL, rotation_requested_by = NULL, rotation_requested_at = NULL WHERE id = ? AND tenant_id = ? AND status <> 'REVOKED'", actor, id, t);
        audit(t, actor, "PAYMENT_ENDPOINT_REVOKED", id, "{}");
        log.info("[PaymentEvents] PAYMENT_ENDPOINT_REVOKED tenant={} by={} endpoint={}", t, actor, id);
        return one(t, id);
    }

    /** Events newest first. {@code handling} narrows to one state; null means the ones that need a person (unmatched, failed, contradictory). */
    @Transactional(readOnly = true)
    public List<EventRow> events(TenantId tenantId, String handling, int limit) {
        if (handling != null && !PaymentEventRules.validHandling(handling)) throw new HandyFlowException("Unknown state.", HttpStatus.BAD_REQUEST, "PAYMENT_EVENT_STATE");
        int n = Math.max(1, Math.min(limit, 200));
        if (handling == null)
            return jdbc.query("SELECT " + EVENT_COLUMNS + " FROM payment_events WHERE tenant_id = ? AND handling IN ('UNMATCHED', 'FAILED', 'CONTRADICTORY') ORDER BY received_at DESC LIMIT ?",
                    (rs, i) -> event(rs), tenantId.getValue(), n);
        return jdbc.query("SELECT " + EVENT_COLUMNS + " FROM payment_events WHERE tenant_id = ? AND handling = ? ORDER BY received_at DESC LIMIT ?",
                (rs, i) -> event(rs), tenantId.getValue(), handling, n);
    }

    @Transactional(readOnly = true)
    public EventDetail event(TenantId tenantId, UUID id) {
        List<EventDetail> r = jdbc.query("SELECT " + EVENT_COLUMNS + ", redacted_body, last_conflict_sha256 FROM payment_events WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new EventDetail(event(rs), rs.getString("redacted_body"), rs.getString("last_conflict_sha256") == null ? null : rs.getString("last_conflict_sha256").strip(), null),
                id, tenantId.getValue());
        if (r.isEmpty()) throw new HandyFlowException("That event was not found.", HttpStatus.NOT_FOUND, "PAYMENT_EVENT_NOT_FOUND");
        EventDetail d = r.get(0);
        return new EventDetail(d.event(), d.redactedBody(), d.lastConflictSha256(), proposal(tenantId.getValue(), d));
    }

    /**
     * What a matched event WOULD mean, for a person to read. Null unless the event is MATCHED, its endpoint has a status field mapped, and the owning
     * module is installed. Nothing is applied: this reads the stored (redacted) body and asks the owning module, read only, what it knows.
     */
    private PaymentEventRules.Proposal proposal(UUID tenant, EventDetail d) {
        EventRow e = d.event();
        if (!"MATCHED".equals(e.handling()) || e.matchedModule() == null || e.paymentReference() == null || d.redactedBody() == null) return null;
        List<Mapping> maps = jdbc.query("SELECT status_path, amount_path, amount_in_cents, paid_values, failed_values, refund_values FROM payment_event_endpoints WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new Mapping(rs.getString("status_path"), rs.getString("amount_path"), rs.getBoolean("amount_in_cents"), rs.getString("paid_values"), rs.getString("failed_values"), rs.getString("refund_values")),
                e.endpointId(), tenant);
        if (maps.isEmpty() || maps.get(0).statusPath() == null) return null;
        Mapping m = maps.get(0);
        String status = null, amount = null;
        try {
            JsonNode root = JSON.readTree(d.redactedBody());
            status = PaymentEventIntakeService.text(root, m.statusPath());
            amount = m.amountPath() == null ? null : PaymentEventIntakeService.text(root, m.amountPath());
        } catch (Exception ex) { log.warn("[PaymentEvents] A stored body could not be read for a proposal event={}", e.id()); }
        PaymentEventMatcher.Expectation x = null;
        for (PaymentEventMatcher mt : matchers.orderedStream().toList()) {
            if (!e.matchedModule().equals(mt.module())) continue;
            try { x = mt.expectation(tenant, e.provider(), e.paymentReference()).orElse(null); }
            catch (RuntimeException ex) { log.warn("[PaymentEvents] A module could not describe a payment event={} type={}", e.id(), ex.getClass().getSimpleName()); }
        }
        return PaymentEventRules.propose(status, amount, m.amountInCents(), m.paidValues(), m.failedValues(), m.refundValues(), x == null ? null : x.state(), x == null ? null : x.amountDue());
    }

    private static String words(String list) { List<String> v = PaymentEventRules.values(list); return v.isEmpty() ? null : String.join(", ", v); }

    /** Saves where to read the status and amount in this endpoint's notifications, and which status words mean paid, failed or refund. It only feeds the proposal a person reads. */
    @Transactional
    public EndpointView setMapping(TenantId tenantId, UUID id, Mapping m, UUID actor) {
        need(actor);
        UUID t = tenantId.getValue();
        EndpointView e = one(t, id);
        if ("REVOKED".equals(e.status())) throw new HandyFlowException("This endpoint is revoked.", HttpStatus.CONFLICT, "PAYMENT_ENDPOINT_STATE");
        String problem = PaymentEventRules.mappingProblem(m.statusPath(), m.amountPath(), m.paidValues(), m.failedValues(), m.refundValues());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "PAYMENT_ENDPOINT_INVALID");
        jdbc.update("UPDATE payment_event_endpoints SET status_path = ?, amount_path = ?, amount_in_cents = ?, paid_values = ?, failed_values = ?, refund_values = ? WHERE id = ? AND tenant_id = ? AND status <> 'REVOKED'",
                PaymentEventRules.blankToNull(m.statusPath()), PaymentEventRules.blankToNull(m.amountPath()), m.amountInCents(),
                words(m.paidValues()), words(m.failedValues()), words(m.refundValues()), id, t);
        audit(t, actor, "PAYMENT_ENDPOINT_MAPPING_CHANGED", id, "{}");
        log.info("[PaymentEvents] PAYMENT_ENDPOINT_MAPPING_CHANGED tenant={} by={} endpoint={}", t, actor, id);
        return one(t, id);
    }

    /** Closes an event as DONE (handled by hand) or IGNORED, with a note. Only an event that is still open. The event itself is never changed. */
    @Transactional
    public EventRow resolve(TenantId tenantId, UUID id, String outcome, String note, UUID actor) {
        need(actor);
        UUID t = tenantId.getValue();
        List<String> cur = jdbc.query("SELECT handling FROM payment_events WHERE id = ? AND tenant_id = ? FOR UPDATE", (rs, i) -> rs.getString(1), id, t);
        if (cur.isEmpty()) throw new HandyFlowException("That event was not found.", HttpStatus.NOT_FOUND, "PAYMENT_EVENT_NOT_FOUND");
        String problem = PaymentEventRules.resolveProblem(cur.get(0), outcome, note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "PAYMENT_EVENT_RESOLVE");
        jdbc.update("UPDATE payment_events SET handling = ?, handled_by = ?, handled_at = now(), handled_note = ? WHERE id = ? AND tenant_id = ?", outcome, actor, note.strip(), id, t);
        audit(t, actor, "PAYMENT_EVENT_CLOSED", id, "{\"outcome\":\"" + outcome + "\"}");
        log.info("[PaymentEvents] PAYMENT_EVENT_CLOSED tenant={} by={} event={} outcome={}", t, actor, id, outcome);
        return event(tenantId, id).event();
    }

    /** Matches this company's oldest events that are still RECEIVED, once, now. Records who owns each event and changes nothing else. */
    public PaymentEventMatchService.Summary matchNow(TenantId tenantId, UUID actor) {
        need(actor);
        PaymentEventMatchService.Summary r = matching.run(tenantId.getValue(), PaymentEventRules.MATCH_BATCH);
        audit(tenantId.getValue(), actor, "PAYMENT_EVENTS_MATCH_RUN", null,
                "{\"matched\":" + r.matched() + ",\"unmatched\":" + r.unmatched() + ",\"retry\":" + r.retry() + ",\"failed\":" + r.failed() + "}");
        log.info("[PaymentEvents] PAYMENT_EVENTS_MATCH_RUN tenant={} by={} matched={} unmatched={}", tenantId.getValue(), actor, r.matched(), r.unmatched());
        return r;
    }
}
