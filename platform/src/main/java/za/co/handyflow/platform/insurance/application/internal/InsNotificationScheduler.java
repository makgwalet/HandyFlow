package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.model.InsuranceRules;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Nightly at 10:15 SAST, on one server only (a database lease). Three steps in this order, each policy in its own
 * transaction (see {@link InsPolicyLifecycleService}) so one failure never undoes the rest:
 * <ol>
 *   <li>scheduled policies whose start date has come go live (and close the term they renew);</li>
 *   <li>cover that ended before today is marked expired;</li>
 *   <li>reminders at 60, 30, 14, 7 and 1 days before the end, each sent once, as ONE message per company.</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InsNotificationScheduler {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final InsPolicyRepository policyRepository;
    private final InsPolicyLifecycleService lifecycle;
    private final SchedulerLease lease;
    private final InsCertificateReminderService certificates;
    private final InsPrepaymentService prepayments;

    @Scheduled(cron = "0 15 10 * * *", zone = "Africa/Johannesburg")
    public void runDailySweep() {
        lease.runExclusively("insurance-daily-sweep", Duration.ofMinutes(30), this::sweep);
    }

    /** Public so a test or an admin job can run one sweep for a given day. */
    public void sweep() {
        LocalDate today = LocalDate.now(SAST);
        int started = each(policyRepository.findDueToStartIds(today), today, lifecycle::activateOne, "start");
        int expired = each(policyRepository.findExpiredIds(today), today, lifecycle::expireOne, "expiry");
        int reminded = remind(today);
        int certs = remindCertificates(today);
        int released = releasePrepaid(today);
        log.info("[Insurance] Daily sweep — {} started, {} expired, {} reminders sent, {} certificates reminded, {} prepaid parts released", started, expired, reminded, certs, released);
    }

    /** One reminder per company, listing every policy that reached a new stage today. */
    private int remind(LocalDate today) {
        List<UUID> ids = policyRepository.findReminderCandidateIds(today, today.plusDays(InsuranceRules.REMINDER_STAGES[0]));
        Map<TenantId, List<UUID>> byTenant = new LinkedHashMap<>();
        for (InsPolicy p : policyRepository.findAllById(ids)) byTenant.computeIfAbsent(p.getTenantId(), k -> new ArrayList<>()).add(p.getId());
        int sent = 0;
        for (Map.Entry<TenantId, List<UUID>> e : byTenant.entrySet()) {
            try {
                sent += lifecycle.remindTenant(e.getKey(), e.getValue(), today);
            } catch (Exception ex) {
                log.error("[Insurance] reminder step failed for tenant={}: {}", e.getKey().getValue(), ex.getMessage(), ex);
            }
        }
        return sent;
    }

    /** One reminder per company for contractor certificates reaching a new stage; a failure for one company does not stop the rest. */
    private int remindCertificates(LocalDate today) {
        int sent = 0;
        try {
            for (Map.Entry<UUID, List<InsCertificateReminderService.Candidate>> e : certificates.candidates(today).entrySet()) {
                try { sent += certificates.remindTenant(e.getKey(), e.getValue(), today); }
                catch (Exception ex) { log.error("[Insurance] certificate reminders failed for tenant={}: {}", e.getKey(), ex.getMessage(), ex); }
            }
        } catch (Exception ex) {
            log.error("[Insurance] certificate reminder step failed: {}", ex.getMessage(), ex);
        }
        return sent;
    }

    /** Moves each month's part of a prepaid premium to expense. One failure never stops the rest. */
    private int releasePrepaid(LocalDate today) {
        int done = 0;
        try {
            for (InsPrepaymentService.Due d : prepayments.due(today)) {
                try { if (prepayments.release(d)) done++; }
                catch (Exception ex) { log.error("[Insurance] prepaid release failed for {}: {}", d.id(), ex.getMessage(), ex); }
            }
        } catch (Exception ex) {
            log.error("[Insurance] prepaid release step failed: {}", ex.getMessage(), ex);
        }
        return done;
    }

    private int each(List<UUID> ids, LocalDate today, BiPredicate<UUID, LocalDate> step, String what) {
        int done = 0;
        for (UUID id : ids) {
            try {
                if (step.test(id, today)) done++;
            } catch (Exception e) {
                log.error("[Insurance] {} step failed for policy={}: {}", what, id, e.getMessage(), e);
            }
        }
        return done;
    }
}
