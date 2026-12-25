package za.co.handyflow.platform.paymentevents.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.paymentevents.PaymentEventMatcher;
import za.co.handyflow.platform.paymentevents.domain.rules.PaymentEventRules;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Matches events that are still RECEIVED to the module that owns the payment (patch 1018). It asks every installed {@link PaymentEventMatcher}
 * and records the answer; it never pays, refunds, changes a booking or posts anything, and it never changes the event itself.
 *
 * <p>An event is only changed while it is still RECEIVED, so a person's decision or a contradiction found meanwhile is never overwritten.
 * If a matcher fails, the event is not matched on a partial answer: it stays RECEIVED and is tried again, and after
 * {@link PaymentEventRules#MAX_MATCH_ATTEMPTS} tries it becomes FAILED for a person. Logs carry ids only.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEventMatchService {

    public record Summary(int matched, int unmatched, int retry, int failed) {}

    private final JdbcTemplate jdbc;
    private final ObjectProvider<PaymentEventMatcher> matchers;

    /** One pass over the oldest RECEIVED events, for one company or (null) all of them. */
    public Summary run(UUID tenantId, int limit) {
        int n = Math.max(1, Math.min(limit, PaymentEventRules.MATCH_BATCH));
        List<PaymentEventMatcher> all = matchers.orderedStream().toList();
        List<Object[]> rows = tenantId == null
                ? jdbc.query("SELECT id, tenant_id, provider, payment_reference, match_attempts FROM payment_events WHERE handling = 'RECEIVED' ORDER BY received_at LIMIT ?",
                        (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getInt(5)}, n)
                : jdbc.query("SELECT id, tenant_id, provider, payment_reference, match_attempts FROM payment_events WHERE handling = 'RECEIVED' AND tenant_id = ? ORDER BY received_at LIMIT ?",
                        (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getInt(5)}, tenantId, n);
        int matched = 0, unmatched = 0, retry = 0, failed = 0;
        for (Object[] r : rows) {
            UUID id = (UUID) r[0], tenant = (UUID) r[1];
            String provider = (String) r[2], reference = (String) r[3];
            int attempts = (Integer) r[4];
            List<String> owners = new ArrayList<>();
            boolean broke = false;
            if (reference != null && !reference.isBlank()) {
                for (PaymentEventMatcher m : all) {
                    try {
                        String code = m.module();
                        if (!PaymentEventRules.validModule(code)) { broke = true; log.warn("[PaymentEvents] A matcher has an unusable module code event={}", id); continue; }
                        if (m.owns(tenant, provider, reference)) owners.add(code);
                    } catch (RuntimeException ex) {
                        broke = true;
                        log.warn("[PaymentEvents] A matcher failed event={} type={}", id, ex.getClass().getSimpleName());
                    }
                }
            }
            if (broke) {
                if (attempts + 1 >= PaymentEventRules.MAX_MATCH_ATTEMPTS) {
                    if (jdbc.update("UPDATE payment_events SET handling = 'FAILED', match_attempts = ?, match_note = ? WHERE id = ? AND handling = 'RECEIVED'",
                            attempts + 1, "A matcher failed too many times.", id) == 1) failed++;
                } else if (jdbc.update("UPDATE payment_events SET match_attempts = ? WHERE id = ? AND handling = 'RECEIVED'", attempts + 1, id) == 1) retry++;
                continue;
            }
            PaymentEventRules.MatchDecision d = PaymentEventRules.decide(reference, owners);
            int done = "MATCHED".equals(d.handling())
                    ? jdbc.update("UPDATE payment_events SET handling = 'MATCHED', matched_module = ?, matched_at = now(), match_note = NULL WHERE id = ? AND handling = 'RECEIVED'", d.module(), id)
                    : jdbc.update("UPDATE payment_events SET handling = 'UNMATCHED', match_note = ? WHERE id = ? AND handling = 'RECEIVED'", d.note(), id);
            if (done == 1) { if ("MATCHED".equals(d.handling())) matched++; else unmatched++; }
        }
        if (matched + unmatched + retry + failed > 0) log.info("[PaymentEvents] Matching pass matched={} unmatched={} retry={} failed={}", matched, unmatched, retry, failed);
        return new Summary(matched, unmatched, retry, failed);
    }
}
