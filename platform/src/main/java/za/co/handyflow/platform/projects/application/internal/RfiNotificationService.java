package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.UserRecipientResolver;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.*;

/**
 * Emails for the RFI workflow: assigned to you, clarification requested, and overdue escalation.
 * (Submission and response notices stay in PmNotificationService.)
 *
 * Every method is @Async on the bounded "notificationExecutor" pool and swallows its own failures —
 * a failed email must never roll back the RFI change that triggered it. Recipients are de-duplicated
 * by email address, so someone who is both assignee and tenant admin gets one message, not two.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RfiNotificationService {

    private final ProjectsMailer           mailer;
    private final TenantAdminRecipients tenantAdminRecipients;
    private final UserRecipientResolver userRecipientResolver;

    @Value("${app.notifications.enabled:true}")
    private boolean notificationsEnabled;

    @Value("${app.frontend.url:}")
    private String frontendUrl;

    @Async("notificationExecutor")
    public void notifyAssigned(UUID tenantId, String projectName, String rfiNumber, String title,
                               UUID assigneeId, String assignedBy) {
        if (assigneeId == null) return;
        send(tenantId, recipients(tenantId, assigneeId, false),
                rfiNumber + " assigned to you — " + projectName,
                ProjectEmails.rfiAssigned(projectName, rfiNumber, title, assignedBy, frontendUrl));
    }

    @Async("notificationExecutor")
    public void notifyClarification(UUID tenantId, String projectName, String rfiNumber, String title,
                                    String comment, UUID responderId) {
        if (responderId == null) return;
        send(tenantId, recipients(tenantId, responderId, false),
                rfiNumber + " — clarification requested — " + projectName,
                ProjectEmails.rfiClarification(projectName, rfiNumber, title, comment, frontendUrl));
    }

    /** Level 2 and 3 are worded as urgent. Goes to the assignee (if any) and the tenant admins. */
    @Async("notificationExecutor")
    public void notifyOverdue(UUID tenantId, String projectName, String rfiNumber, String title,
                              LocalDate dueDate, int daysOverdue, int level, UUID assigneeId) {
        String urgency = level >= 3 ? "URGENT — " : level == 2 ? "Overdue a week — " : "Overdue — ";
        send(tenantId, recipients(tenantId, assigneeId, true),
                urgency + rfiNumber + " unanswered — " + projectName,
                ProjectEmails.rfiOverdue(projectName, rfiNumber, title, String.valueOf(dueDate), daysOverdue, frontendUrl));
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private List<Recipient> recipients(UUID tenantId, UUID userId, boolean includeAdmins) {
        Map<String, Recipient> byEmail = new LinkedHashMap<>();
        try {
            if (userId != null) {
                userRecipientResolver.resolveUser(TenantId.of(tenantId), userId)
                        .ifPresent(r -> add(byEmail, r));
            }
            if (includeAdmins) {
                tenantAdminRecipients.resolveTenantAdmins(TenantId.of(tenantId)).forEach(r -> add(byEmail, r));
            }
        } catch (Exception e) {
            log.warn("[RFI] Could not resolve notification recipients for tenant={}: {}", tenantId, e.getMessage());
        }
        return List.copyOf(byEmail.values());
    }

    private static void add(Map<String, Recipient> byEmail, Recipient r) {
        if (r.email() != null && !r.email().isBlank()) byEmail.putIfAbsent(r.email().toLowerCase(), r);
    }

    private void send(UUID tenantId, List<Recipient> to, String subject, za.co.handyflow.platform.shared.email.CustomerEmail.Content content) {
        if (!notificationsEnabled) {
            log.debug("[RFI] Notifications disabled — skipping: {}", subject);
            return;
        }
        for (Recipient r : to) {
            try {
                mailer.send(TenantId.of(tenantId), r.email(), subject, content, false);
            } catch (Exception e) {
                log.error("[RFI] Failed to email {}: {}", r.email(), e.getMessage());
            }
        }
    }
}
