package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClient;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayClientRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayDeadlineRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayInputPeriodRepository;
import za.co.handyflow.platform.payrollbureau.domain.rules.NotificationRules;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Daily reminders to clients: SARS deadlines that are close, and input periods about to close with nothing submitted.
 * Runs outside any tenant, so it reads across tenants and hands each client to the notification service, which sends each person each reminder once.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayrollBureauNotificationScheduler {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final PayDeadlineRepository deadlineRepo;
    private final PayInputPeriodRepository inputRepo;
    private final PayClientRepository clientRepo;
    private final PayClientNotificationService notices;

    @Scheduled(cron = "0 30 7 * * *", zone = "Africa/Johannesburg")
    public void remind() {
        SchedulerLease.run(lease, "payrollbureau.PayrollBureauNotificationScheduler.remind", Duration.ofMinutes(60), this::remindNow);
    }

    void remindNow() {
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg"));
        int sent = 0;
        for (var d : deadlineRepo.findAllUnfiledDueBetween(today, today.plusDays(NotificationRules.DEADLINE_DAYS[0]))) {
            try {
                Integer t = NotificationRules.threshold(today, d.getAdjustedDueDate(), NotificationRules.DEADLINE_DAYS);
                if (t == null) continue;
                PayClient c = clientRepo.findActiveById(d.getTenantId(), d.getPayClientId()).orElse(null);
                if (c == null) continue;
                long left = ChronoUnit.DAYS.between(today, d.getAdjustedDueDate());
                sent += notices.notify(c, NotificationRules.DEADLINE_NEAR, NotificationRules.key(d.getId().toString(), t),
                        "SARS " + d.getDeadlineType().replace('_', ' ') + " is due " + NotificationRules.dayWords(left),
                        "A SARS deadline is coming up",
                        "The " + d.getDeadlineType().replace('_', ' ') + " submission for " + c.getTradingName() + " is due " + NotificationRules.dayWords(left) + " (" + d.getAdjustedDueDate() + "). Your bureau is handling it; nothing is needed from you unless they have asked for something.");
            } catch (Exception e) {
                log.error("Deadline reminder failed deadline={}: {}", d.getId(), e.getMessage(), e);
            }
        }
        for (var p : inputRepo.findAllOpenWithCutoffBetween(today, today.plusDays(NotificationRules.INPUT_DAYS[0]))) {
            try {
                Integer t = NotificationRules.threshold(today, p.getCutoffDate(), NotificationRules.INPUT_DAYS);
                if (t == null) continue;
                PayClient c = clientRepo.findActiveById(p.getTenantId(), p.getPayClientId()).orElse(null);
                if (c == null) continue;
                long left = ChronoUnit.DAYS.between(today, p.getCutoffDate());
                sent += notices.notify(c, NotificationRules.INPUTS_DUE, NotificationRules.key(p.getId().toString(), t),
                        "Payroll inputs are due " + NotificationRules.dayWords(left),
                        "Your payroll inputs are due " + NotificationRules.dayWords(left),
                        "Please add overtime, leave and other changes for " + p.getPeriodStart() + " to " + p.getPeriodEnd() + " and submit them in your portal by " + p.getCutoffDate() + ", so employees are paid on time.");
            } catch (Exception e) {
                log.error("Input reminder failed period={}: {}", p.getId(), e.getMessage(), e);
            }
        }
        if (sent > 0) log.info("PayrollBureauNotificationScheduler: sent {} client reminders", sent);
    }
}
