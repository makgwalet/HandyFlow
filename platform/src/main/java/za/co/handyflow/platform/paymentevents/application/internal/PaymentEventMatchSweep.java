package za.co.handyflow.platform.paymentevents.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.paymentevents.config.PaymentEventProperties;
import za.co.handyflow.platform.paymentevents.domain.rules.PaymentEventRules;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;

/** Matches new events in the background once a minute (patch 1018). Does nothing unless handyflow.payment-events.match-enabled is true (off by default). */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventMatchSweep {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final PaymentEventProperties properties;
    private final PaymentEventMatchService matching;

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void sweep() {
        SchedulerLease.run(lease, "paymentevents.PaymentEventMatchSweep.sweep", Duration.ofMinutes(10), this::sweepNow);
    }

    void sweepNow() {
        if (!properties.isMatchEnabled()) return;
        try { matching.run(null, PaymentEventRules.MATCH_BATCH); }
        catch (RuntimeException ex) { log.warn("[PaymentEvents] The matching sweep failed type={}", ex.getClass().getSimpleName()); }
    }
}
