package za.co.handyflow.platform.earthmoving.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.earthmoving.domain.model.EarthAsset;
import za.co.handyflow.platform.earthmoving.domain.model.EarthDeployment;
import za.co.handyflow.platform.earthmoving.domain.repository.EarthAssetRepository;
import za.co.handyflow.platform.earthmoving.domain.repository.EarthDeploymentRepository;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.SchedulerLease;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

/**
 * Every morning, tells the company when a machine's planned hire end is a week away or tomorrow, so it can be extended,
 * collected or billed instead of overstaying unnoticed. A day is only reminded on the exact lead days, so nothing repeats.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EarthHireEndingService {
    /** Days before the planned end date on which a reminder goes out. */
    public static final List<Integer> LEAD_DAYS = List.of(7, 1);

    private final EarthDeploymentRepository deployments;
    private final EarthAssetRepository assets;
    private final NotificationService notifications;
    private final TenantAdminRecipients admins;
    private final SchedulerLease lease;

    @Scheduled(cron = "0 45 6 * * *", zone = "Africa/Johannesburg")
    public void daily() {
        lease.runExclusively("earthmoving-hire-ending", Duration.ofMinutes(30), () -> sweep(EarthHireService.today()));
    }

    /** Returns how many reminders were sent. */
    public int sweep(LocalDate today) {
        int sent = 0;
        for (int lead : LEAD_DAYS) {
            for (EarthDeployment d : deployments.findOpenEndingOn(today.plusDays(lead))) {
                try { if (remind(d, lead)) sent++; }
                catch (Exception e) { log.error("[Earthmoving] Hire-ending reminder failed for deployment {}: {}", d.getId(), e.getMessage(), e); }
            }
        }
        return sent;
    }

    private boolean remind(EarthDeployment d, int lead) {
        List<Recipient> to = admins.resolveTenantAdmins(d.getTenantId());
        if (to.isEmpty()) return false;
        EarthAsset asset = assets.findActiveById(d.getTenantId(), d.getAssetId()).orElse(null);
        if (asset == null) return false;
        String machine = asset.getFleetNumber() != null ? asset.getFleetNumber() + " (" + asset.getName() + ")" : asset.getName();
        String who = d.getClientName() == null || d.getClientName().isBlank() ? d.getSiteName() : d.getClientName();
        String when = lead == 1 ? "tomorrow" : "in " + lead + " days";
        notifications.send(NotificationRequest.builder()
                .tenantId(d.getTenantId())
                .type(NotificationType.ASSET_HIRE_ENDING_SOON)
                .title("Hire ending " + when + ": " + machine)
                .message(machine + " is planned to come off hire from " + who + " " + when + " (" + d.getPlannedEndDate()
                        + "). Extend the hire, arrange collection, or expect the final charge.")
                .actionUrl("/earthmoving/deployments")
                .sourceModule("earthmoving")
                .sourceEntityId(d.getId().toString())
                .recipients(to)
                .build());
        return true;
    }
}
