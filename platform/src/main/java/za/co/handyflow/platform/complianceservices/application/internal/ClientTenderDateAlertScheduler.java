package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTender;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRepository;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationSeverity;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenderDateAlertRules;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Nightly warning about the closing, briefing and site inspection dates of tenders a practice is preparing for its clients, the counterpart of
 * compliancetender.TenderDateAlertScheduler (same days, same rules from {@link TenderDateAlertRules}, same recipients). Runs at 07:20 so the two messages do not
 * land at the same moment. One message per practice per night.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClientTenderDateAlertScheduler {

    private final ClientTenderRepository tenderRepository;
    private final NotificationService notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;

    @Scheduled(cron = "0 20 7 * * *")
    public void checkClientTenderDates() {
        LocalDate today = LocalDate.now();
        List<ClientTender> candidates = tenderRepository.findPreparingWithDatesAcrossTenants(today.minusDays(1), today.plusDays(7));
        Map<UUID, List<ClientTender>> byTenant = candidates.stream().collect(Collectors.groupingBy(t -> t.getTenantId().getValue()));
        int sent = 0;
        for (Map.Entry<UUID, List<ClientTender>> e : byTenant.entrySet()) {
            try {
                sent += alertTenant(TenantId.of(e.getKey()), today, e.getValue());
            } catch (Exception ex) {
                log.error("[ClientTender] Date alert failed for tenant={}: {}", e.getKey(), ex.getMessage(), ex);
            }
        }
        log.info("[ClientTender] Date check complete — {} alerts raised", sent);
    }

    @Transactional(readOnly = true)
    int alertTenant(TenantId tenantId, LocalDate today, List<ClientTender> tenders) {
        List<String> lines = new ArrayList<>();
        boolean critical = false;
        for (ClientTender t : tenders) {
            String label = t.getTenderNumber() + " " + t.getName();
            for (TenderDateAlertRules.Alert a : TenderDateAlertRules.alerts(today, t.getClosingDate(), t.getBriefingDate(), t.getSiteInspectionDate())) {
                lines.add(a.describe(label));
                critical |= a.critical();
            }
        }
        if (lines.isEmpty()) return 0;
        List<Recipient> admins = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (admins.isEmpty()) {
            log.warn("[ClientTender] {} tender date alert(s) for tenant={} but no admin recipients could be resolved", lines.size(), tenantId.getValue());
            return lines.size();
        }
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(critical ? NotificationType.TENDER_DATE_CRITICAL : NotificationType.TENDER_DATE_APPROACHING)
                .severity(critical ? NotificationSeverity.CRITICAL : NotificationSeverity.WARNING)
                .title(lines.size() == 1 ? "Client tender date: " + lines.get(0) : lines.size() + " client tender dates need attention")
                .message(String.join(" | ", lines))
                .actionUrl("/complianceservices/queue")
                .sourceModule("complianceservices")
                .recipients(admins)
                .build());
        log.info("[ClientTender] Date alert sent tenant={} alerts={} critical={}", tenantId.getValue(), lines.size(), critical);
        return lines.size();
    }
}
