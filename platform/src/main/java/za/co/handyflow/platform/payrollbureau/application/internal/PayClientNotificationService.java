package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClient;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClientNotification;
import za.co.handyflow.platform.payrollbureau.domain.model.PayPortalAccessGrant;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayClientNotificationRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayPortalAccessGrantRepository;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;

import java.util.List;

/**
 * Emails a client's portal users about their payroll. Each person gets each notice once. A failure here never stops the payroll work
 * that triggered it, and the whole thing is off until app.payrollbureau.notifications.enabled is set to true.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayClientNotificationService {

    private final PayPortalAccessGrantRepository grantRepo;
    private final PayClientNotificationRepository notificationRepo;
    private final EmailService emailService;

    @Value("${app.payrollbureau.notifications.enabled:false}")
    private boolean enabled;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    /** Sends the notice to everyone with active access to the client who has not had it. Returns how many were sent. */
    public int notify(PayClient client, String eventType, String refKey, String subject, String headline, String detail) {
        if (!enabled) return 0;
        int sent = 0;
        try {
            String link = frontendUrl + "/payroll-bureau/portal/clients/" + client.getId();
            List<PayPortalAccessGrant> grants = grantRepo.findActiveForClient(client.getTenantId(), client.getId());
            for (PayPortalAccessGrant g : grants) {
                String email = g.getInviteEmail();
                if (email == null || email.isBlank()) continue;
                String to = email.trim().toLowerCase();
                if (notificationRepo.alreadySent(client.getId(), eventType, refKey, to)) continue;
                try {
                    emailService.send(to, subject, EmailTemplates.payrollClientNotice(client.getTradingName(), headline, detail, link));
                    notificationRepo.save(PayClientNotification.of(client.getTenantId(), client.getId(), eventType, refKey, to));
                    sent++;
                } catch (Exception e) {
                    log.warn("Client notice not sent client={} event={} : {}", client.getId(), eventType, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("Client notices failed client={} event={} : {}", client.getId(), eventType, e.getMessage());
        }
        return sent;
    }

}
