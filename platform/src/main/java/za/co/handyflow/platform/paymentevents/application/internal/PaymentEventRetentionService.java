package za.co.handyflow.platform.paymentevents.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.paymentevents.config.PaymentEventProperties;
import za.co.handyflow.platform.paymentevents.domain.rules.PaymentEventRules;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

/**
 * Clears the stored body text of old, closed payment events (patch 1021). Off by default (handyflow.payment-events.retention-enabled).
 *
 * <p>Only the body text goes: the event, its hash, reference and handling history stay. Only events closed by a person (DONE or IGNORED) at least
 * {@code retention-days} days ago are touched, so an open, failed, contradictory, unmatched or matched event keeps its body. The database guard allows
 * exactly this one change and never lets a body be put back. Logs carry counts only.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventRetentionService {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final JdbcTemplate jdbc;
    private final PaymentEventProperties properties;

    @Scheduled(cron = "0 30 3 * * *", zone = "Africa/Johannesburg")
    public void sweep() {
        SchedulerLease.run(lease, "paymentevents.PaymentEventRetentionService.sweep", Duration.ofMinutes(60), this::sweepNow);
    }

    void sweepNow() {
        if (!properties.isRetentionEnabled()) return;
        try { clearOld(Instant.now()); }
        catch (RuntimeException ex) { log.warn("[PaymentEvents] Clearing old bodies failed type={}", ex.getClass().getSimpleName()); }
    }

    /** One batch. Returns how many bodies were cleared (0 when the number of days cannot be used). */
    public int clearOld(Instant now) {
        String problem = PaymentEventRules.retentionProblem(properties.getRetentionDays());
        if (problem != null) { log.warn("[PaymentEvents] Retention days not usable, nothing cleared: {}", problem); return 0; }
        Instant cutoff = PaymentEventRules.retentionCutoff(now, properties.getRetentionDays());
        int n = jdbc.update("UPDATE payment_events SET redacted_body = NULL, body_cleared_at = ? WHERE id IN ("
                        + "SELECT id FROM payment_events WHERE redacted_body IS NOT NULL AND handling IN ('DONE', 'IGNORED') AND handled_at IS NOT NULL AND handled_at < ? "
                        + "ORDER BY handled_at LIMIT ?)",
                Timestamp.from(now), Timestamp.from(cutoff), PaymentEventRules.RETENTION_BATCH);
        if (n > 0) log.info("[PaymentEvents] Cleared {} old stored bodies", n);
        return n;
    }
}
