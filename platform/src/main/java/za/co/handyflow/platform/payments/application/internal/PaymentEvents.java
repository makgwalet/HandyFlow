package za.co.handyflow.platform.payments.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.payments.PaymentProvider;
import za.co.handyflow.platform.payments.PaymentProvider.Event;
import za.co.handyflow.platform.payments.PaymentProvider.EventKind;
import za.co.handyflow.platform.payments.PaymentProvider.NoAnswer;
import za.co.handyflow.platform.payments.PaymentProvider.NotGenuine;
import za.co.handyflow.platform.payments.PaymentProvider.Outcome;
import za.co.handyflow.platform.payments.PaymentProvider.RefundState;
import za.co.handyflow.platform.payments.PaymentProvider.State;
import za.co.handyflow.platform.payments.application.internal.PaymentStore.Row;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Notifications of the provider. Genuine first, then stored without personal data, then handled. A payment notification only says "look": what counts is
 * what the provider answers when we ask about our own reference. So a late, repeated or out-of-order notification cannot do harm.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEvents {

    public enum Result { STORED, REPEAT, NOT_GENUINE, OFF }

    static final int MAX_ATTEMPTS = 20;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final PaymentSettings settings;
    private final PaymentStore store;
    private final PaymentService payments;
    private final SchedulerLease lease;
    private final Clock clock;

    public Result receive(String providerCode, Map<String, String> headers, byte[] body) {
        PaymentProvider p = settings.provider().orElse(null);
        if (p == null || !p.code().equalsIgnoreCase(providerCode)) return Result.OFF;
        Event e;
        try {
            e = p.verifyEvent(headers, body, clock.instant());
        } catch (NotGenuine x) {
            log.warn("[PAYMENTS] refused a notification: {}", x.getMessage());   // nothing is stored, so an outsider cannot fill the table
            return Result.NOT_GENUINE;
        }
        UUID id = UUID.randomUUID();
        boolean fresh = Boolean.TRUE.equals(tx.execute(s -> {
            int n = jdbc.update("""
                INSERT INTO payment_provider_events (id, provider, event_key, event_type, kind, refund_state, refund_id, refund_amount, reference, live, body_sha256, redacted_body, received_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (provider, event_key) DO NOTHING
                """, id, p.code(), e.key(), e.type(), e.kind().name(), e.refund() == null ? null : e.refund().name(), e.refundId(), e.refundAmount(), e.reference(), e.live(),
                    PaymentStore.sha256(new String(body, StandardCharsets.ISO_8859_1)), e.redactedBody(), store.now());
            if (n == 0) jdbc.update("UPDATE payment_provider_events SET repeats = repeats + 1 WHERE provider = ? AND event_key = ?", p.code(), e.key());
            return n == 1;
        }));
        if (!fresh) return Result.REPEAT;
        try { handle(id); } catch (RuntimeException x) { log.error("[PAYMENTS] event {} is stored and will be tried again", id, x); }
        return Result.STORED;
    }

    private record Stored(UUID id, String type, EventKind kind, String reference, Boolean live, RefundState refund, String refundId, BigDecimal refundAmount, int attempts) {}

    void handle(UUID id) {
        List<Stored> found = jdbc.query("SELECT * FROM payment_provider_events WHERE id = ? AND handling = 'RECEIVED'", (rs, i) -> new Stored(rs.getObject("id", UUID.class), rs.getString("event_type"),
                EventKind.valueOf(rs.getString("kind")), rs.getString("reference"), (Boolean) rs.getObject("live"), rs.getString("refund_state") == null ? null : RefundState.valueOf(rs.getString("refund_state")),
                rs.getString("refund_id"), rs.getBigDecimal("refund_amount"), rs.getInt("attempts")), id);
        if (found.isEmpty()) return;
        Stored e = found.get(0);
        PaymentProvider provider = payments.provider();
        if (e.kind() == EventKind.OTHER) { done(e, "IGNORED", "Not about a payment of ours", null); return; }
        Row p = e.reference() == null ? null : store.byReference(e.reference());
        if (e.live() != null && e.live() != provider.live()) { review(e, p, "WRONG_MODE", "A " + (e.live() ? "live" : "test") + " notification arrived while the keys are for the other mode"); return; }
        if (p == null) { review(e, null, "UNMATCHED", "No payment of ours has the reference in this notification (" + e.type() + ")"); return; }
        switch (e.kind()) {
            case DISPUTE -> review(e, p, "DISPUTE", "The card holder disputes payment " + p.reference() + " (" + e.type() + "). Answer it on the provider's dashboard in time");
            case REFUND -> refund(e, p);
            default -> payment(e, p, provider);
        }
    }

    private void payment(Stored e, Row p, PaymentProvider provider) {
        Outcome o;
        try {
            o = provider.lookup(p.reference());
        } catch (NoAnswer x) {
            again(e, p, "The provider does not answer");
            return;
        }
        payments.settle(p.id(), o);
        if (o.state() == State.SUCCEEDED) done(e, "DONE", null, p.id());
        else again(e, p, "The notification says paid, the provider's own record does not");
    }

    private void refund(Stored e, Row p) {
        tx.executeWithoutResult(s -> {
            store.lock(p.id());
            List<Map<String, Object>> all = jdbc.queryForList("SELECT id, status, amount, provider_refund_id FROM payment_refunds WHERE payment_id = ? AND status NOT IN ('REQUESTED', 'REJECTED') ORDER BY decided_at", p.id());
            List<Map<String, Object>> ours = e.refundId() == null ? List.of() : all.stream().filter(r -> e.refundId().equals(r.get("provider_refund_id"))).toList();
            if (ours.isEmpty()) ours = all.stream().filter(r -> e.refundAmount() != null && e.refundAmount().compareTo((BigDecimal) r.get("amount")) == 0 && (r.get("provider_refund_id") == null || e.refundId() == null)).toList();
            // Two refunds of the same amount: the one that still waits is the one this is about.
            if (ours.size() > 1) { List<Map<String, Object>> open = ours.stream().filter(r -> List.of("SENDING", "PENDING", "UNKNOWN").contains(r.get("status"))).toList(); ours = open.isEmpty() ? ours.subList(0, 1) : open.subList(0, 1); }
            if (ours.isEmpty()) { review(e, p, "REFUND_NOT_OURS", "The provider refunded something on payment " + p.reference() + " that nobody asked for here"); return; }
            if (!payments.refundSettled((UUID) ours.get(0).get("id"), e.refund(), e.refundId(), null)) { review(e, p, "CONTRADICTION", "The provider now says something else about a refund of payment " + p.reference()); return; }
            if (e.type().endsWith("needs-attention")) { review(e, p, "REFUND_NEEDS_DETAILS", "The provider needs the customer's bank details to refund payment " + p.reference()); return; }
            done(e, "DONE", null, p.id());
        });
    }

    private void again(Stored e, Row p, String why) {
        if (e.attempts() + 1 >= MAX_ATTEMPTS) { review(e, p, "NOT_CONFIRMED", why + ", after " + MAX_ATTEMPTS + " tries. Payment " + p.reference()); return; }
        jdbc.update("UPDATE payment_provider_events SET attempts = attempts + 1, payment_id = ?, note = ? WHERE id = ?", p.id(), why, e.id());
    }

    private void done(Stored e, String handling, String note, UUID payment) {
        jdbc.update("UPDATE payment_provider_events SET handling = ?, note = ?, payment_id = ?, handled_at = ? WHERE id = ? AND handling = 'RECEIVED'", handling, note, payment, store.now(), e.id());
    }

    private void review(Stored e, Row p, String reason, String detail) {
        tx.executeWithoutResult(s -> {
            if (jdbc.update("UPDATE payment_provider_events SET handling = 'REVIEW', note = ?, payment_id = ?, handled_at = ? WHERE id = ? AND handling = 'RECEIVED'", reason, p == null ? null : p.id(), store.now(), e.id()) == 1)
                store.review(reason, detail, e.id(), p == null ? null : p.id(), p == null ? null : p.tenantId());
        });
    }

    // ── What never got an answer ─────────────────────────────────────────────────

    @Scheduled(cron = "30 */5 * * * *", zone = "Africa/Johannesburg")
    public void scheduled() { if (settings.provider().isPresent()) lease.runExclusively("payments-sweep", Duration.ofMinutes(30), this::sweep); }

    /** Asks about payments without an answer, tries stored notifications again and points out refunds that got no answer. So nothing depends on a webhook arriving. */
    public void sweep() {
        Instant now = clock.instant();
        for (Row p : store.stillOpen(now.minus(Duration.ofMinutes(2)), now.minus(Duration.ofMinutes(4)))) {
            try { payments.settle(p.id(), payments.provider().lookup(p.reference())); }
            catch (NoAnswer x) { log.info("[PAYMENTS] still no answer for {}", p.reference()); }
            catch (RuntimeException x) { log.error("[PAYMENTS] payment {} could not be settled", p.id(), x); }
        }
        for (UUID id : jdbc.queryForList("SELECT id FROM payment_provider_events WHERE handling = 'RECEIVED' AND received_at < ? ORDER BY received_at LIMIT 200", UUID.class, Timestamp.from(now.minus(Duration.ofMinutes(1))))) {
            try { handle(id); } catch (RuntimeException x) { log.error("[PAYMENTS] event {} could not be handled", id, x); }
        }
        for (Map<String, Object> r : jdbc.queryForList("SELECT id, payment_id FROM payment_refunds WHERE status = 'SENDING' AND decided_at < ?", Timestamp.from(now.minus(Duration.ofMinutes(10)))))
            tx.executeWithoutResult(s -> payments.refundUnknown((UUID) r.get("id"), store.lock((UUID) r.get("payment_id"))));
    }
}
