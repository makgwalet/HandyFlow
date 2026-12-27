package za.co.handyflow.platform.compliancetender.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationSeverity;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenderDateAlertRules;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Nightly warning about tender closing, briefing and site inspection dates (audit gap: the expiry scheduler covers registrations and deadlines, not tenders).
 * One message per company per night listing every date that hits a milestone today; see {@link TenderDateAlertRules} for the days. Goes to the company's admins,
 * the same recipients as the registration expiry alerts.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TenderDateAlertScheduler {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final TenderRepository tenderRepository;
    private final NotificationService notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;

    @Scheduled(cron = "0 15 7 * * *")
    public void checkTenderDates() {
        SchedulerLease.run(lease, "compliancetender.TenderDateAlertScheduler.checkTenderDates", Duration.ofMinutes(60), this::checkTenderDatesNow);
    }

    void checkTenderDatesNow() {
        LocalDate today = LocalDate.now();
        List<Tender> candidates = tenderRepository.findPreparingWithDatesAcrossTenants(today.minusDays(1), today.plusDays(7));
        Map<UUID, List<Tender>> byTenant = candidates.stream().collect(Collectors.groupingBy(t -> t.getTenantId().getValue()));
        int sent = 0;
        for (Map.Entry<UUID, List<Tender>> e : byTenant.entrySet()) {
            try {
                sent += alertTenant(TenantId.of(e.getKey()), today, e.getValue());
            } catch (Exception ex) {
                log.error("[Tender] Date alert failed for tenant={}: {}", e.getKey(), ex.getMessage(), ex);
            }
        }
        log.info("[Tender] Date check complete — {} alerts raised", sent);
    }

    @Transactional(readOnly = true)
    int alertTenant(TenantId tenantId, LocalDate today, List<Tender> tenders) {
        List<String> lines = new ArrayList<>();
        boolean critical = false;
        for (Tender t : tenders) {
            String label = t.getTenderNumber() + " " + t.getName();
            for (TenderDateAlertRules.Alert a : TenderDateAlertRules.alerts(today, t.getClosingDate(), t.getBriefingDate(), t.getSiteInspectionDate())) {
                lines.add(a.describe(label));
                critical |= a.critical();
            }
        }
        if (lines.isEmpty()) return 0;
        List<Recipient> admins = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (admins.isEmpty()) {
            log.warn("[Tender] {} tender date alert(s) for tenant={} but no admin recipients could be resolved", lines.size(), tenantId.getValue());
            return lines.size();
        }
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(critical ? NotificationType.TENDER_DATE_CRITICAL : NotificationType.TENDER_DATE_APPROACHING)
                .severity(critical ? NotificationSeverity.CRITICAL : NotificationSeverity.WARNING)
                .title(lines.size() == 1 ? "Tender date: " + lines.get(0) : lines.size() + " tender dates need attention")
                .message(String.join(" | ", lines))
                .actionUrl("/compliance/tenders")
                .sourceModule("compliancetender")
                .recipients(admins)
                .build());
        log.info("[Tender] Date alert sent tenant={} alerts={} critical={}", tenantId.getValue(), lines.size(), critical);
        return lines.size();
    }
}
