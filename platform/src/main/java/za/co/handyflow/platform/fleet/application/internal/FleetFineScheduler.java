package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fleet.domain.model.Fine;
import za.co.handyflow.platform.fleet.domain.model.FineStatus;
import za.co.handyflow.platform.fleet.domain.repository.FineRepository;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Daily at 08:10 SAST: reminds the company's admins of fines whose last day to pay at the discount, or to nominate the driver, is close
 * (14, 7, 3 and 1 days out, and on the day). Fines already paid, nominated or cancelled are left alone.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FleetFineScheduler {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.SchedulerLease lease;

    private final FineRepository fineRepository;
    private final NotificationService notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;

    @Scheduled(cron = "0 10 8 * * *", zone = "Africa/Johannesburg")
    public void checkFineDeadlines() {
        if (lease == null) runFineDeadlines(); else lease.runExclusively("fleet-fine-deadlines", java.time.Duration.ofMinutes(30), this::runFineDeadlines);
    }

    void runFineDeadlines() {
        LocalDate today = LocalDate.now(SAST);
        List<Fine> live = fineRepository.findAllByStatusIn(List.of(FineStatus.OPEN, FineStatus.REPRESENTATION));
        Map<TenantId, List<Recipient>> cache = new HashMap<>();
        int sent = 0;
        for (Fine f : live) {
            LocalDate dueBy = FineRules.dueBy(f.getStage(), f.getServedOn(), f.getStageChangedOn());
            if (dueBy == null) continue;
            long left = FineRules.daysLeft(dueBy, today);
            if (!FineRules.alertToday(left)) continue;
            List<Recipient> recipients = cache.computeIfAbsent(f.getTenantId(), tenantAdminRecipients::resolveTenantAdmins);
            if (recipients.isEmpty()) continue;
            boolean open = f.getStatus() == FineStatus.OPEN;
            notificationService.send(NotificationRequest.builder()
                    .tenantId(f.getTenantId())
                    .type(NotificationType.FINE_DEADLINE_APPROACHING)
                    .title("Fine " + f.getNoticeNumber() + ": " + FineRules.when(left) + " (" + f.getRegistration() + ")")
                    .message("Notice " + f.getNoticeNumber() + " for " + f.getRegistration() + " (" + f.getOffence() + "): " + FineRules.when(left)
                            + (open ? " to pay at the discount or name the driver." : " to answer the representation."))
                    .actionUrl(FleetLinks.fine(f.getId()))
                    .sourceModule("fleet")
                    .sourceEntityId(f.getId().toString())
                    .recipients(recipients)
                    .build());
            sent++;
        }
        log.info("Fine deadline sweep complete — open fines checked={} notifications sent={}", live.size(), sent);
    }
}
