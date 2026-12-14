package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Sends transactional emails for Project Management module events.
 *
 * Goes to the company's administrators, sent as the company (name, colour, logo) through {@link ProjectsMailer}.
 *
 * All public methods are @Async — a failed notification must never roll back
 * the business transaction that triggered it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PmNotificationService {

    private final ProjectsMailer mailer;

    // FIX: backlog 9.3 — replaces findAdminEmail()'s raw native SQL
    // query against the tenants table.
    private final TenantAdminRecipients tenantAdminRecipients;

    /** Mirrors app.notifications.enabled in application.yaml */
    @Value("${app.notifications.enabled:true}")
    private boolean notificationsEnabled;

    @Value("${app.frontend.url:}")
    private String frontendUrl;

    // ─── Change Orders ────────────────────────────────────────────────────────

    @Async
    public void notifyChangeOrderApproved(UUID tenantId, String projectName,
                                          String coNumber, String approvedBy) {
        send(tenantId, "Change Order Approved — " + projectName,
                ProjectEmails.changeOrderApproved(projectName, coNumber, approvedBy, frontendUrl));
    }

    // ─── Milestones ───────────────────────────────────────────────────────────

    @Async
    public void notifyMilestoneOverdue(UUID tenantId, String projectName,
                                       String milestoneTitle, String plannedEnd) {
        send(tenantId, "Milestone Overdue — " + projectName,
                ProjectEmails.milestoneOverdue(projectName, milestoneTitle, plannedEnd, frontendUrl));
    }

    // ─── Risks ────────────────────────────────────────────────────────────────

    @Async
    public void notifyRiskEscalated(UUID tenantId, String projectName,
                                    String riskTitle, String rating) {
        send(tenantId, "Risk Escalated to " + rating + " — " + projectName,
                ProjectEmails.riskEscalated(projectName, riskTitle, rating, frontendUrl));
    }

    @Async
    public void notifySafetyReminder(UUID tenantId, String projectName, List<String> lines) {
        send(tenantId, "Safety reminder — " + projectName, ProjectEmails.safetyReminder(projectName, lines, frontendUrl));
    }

    @Async
    public void notifyPortalLinksRunningOut(UUID tenantId, List<String> lines) {
        send(tenantId, "Client portal links need renewing", ProjectEmails.portalLinksRunningOut(lines, frontendUrl));
    }

    // ─── RFIs ─────────────────────────────────────────────────────────────────

    @Async
    public void notifyRfiSubmitted(UUID tenantId, String projectName,
                                   String rfiNumber, String rfiTitle) {
        send(tenantId, rfiNumber + " Submitted — " + projectName,
                ProjectEmails.rfiSubmitted(projectName, rfiNumber, rfiTitle, frontendUrl));
    }

    @Async
    public void notifyRfiResponded(UUID tenantId, String projectName,
                                   String rfiNumber, String rfiTitle, String respondedBy) {
        send(tenantId, rfiNumber + " Responded — " + projectName,
                ProjectEmails.rfiResponded(projectName, rfiNumber, rfiTitle, respondedBy, frontendUrl));
    }

    // ─── Send infrastructure ──────────────────────────────────────────────────

    private void send(UUID tenantId, String subject, Content content) {
        if (!notificationsEnabled) {
            log.debug("[PM] Notifications disabled — skipping: {}", subject);
            return;
        }
        List<Recipient> admins = tenantAdminRecipients.resolveTenantAdmins(TenantId.of(tenantId));
        if (admins.isEmpty()) {
            log.info("[PM] No admin recipients for tenant={} — skipping: {}", tenantId, subject);
            return;
        }
        for (Recipient admin : admins) {
            if (admin.email() == null || admin.email().isBlank()) continue;
            mailer.send(TenantId.of(tenantId), admin.email(), subject, content, false);
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    // FIX: escaped key via esc() but never value -- and value is exactly
    // where the real risk is: coNumber, approvedBy, milestoneTitle,
    // riskTitle, rfiNumber, rfiTitle, respondedBy are all genuinely
    // user-entered strings passed through it. Checked every one of this
    // file's 9 call sites before centralizing this fix -- 8 are plain
    // text and safe to escape here; the 9th (notifyRiskEscalated's
    // "Rating" badge) deliberately builds its own <span> markup and
    // bypasses this helper entirely rather than going through it, since
    // `rating` there is a DB-column-constrained value ("RED"/"AMBER"),
    // not free text, and escaping would have broken its colour styling.
    // package-private (not private) so PmNotificationServiceEscapingTest,
    // in the same package, can exercise it directly.
    static String kv(String key, String value) {
        return "<table style='width:100%;border-collapse:collapse;margin:10px 0'><tr>" +
                "<td style='font-size:12px;color:#94A3B8;font-weight:600;text-transform:uppercase;" +
                "letter-spacing:0.04em;padding:5px 0;width:130px;vertical-align:top'>" + esc(key) + "</td>" +
                "<td style='font-size:14px;color:#0F172A;font-weight:600;padding:5px 0 5px 12px;" +
                "vertical-align:top'>" + esc(value) + "</td>" +
                "</tr></table>";
    }


    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }
}