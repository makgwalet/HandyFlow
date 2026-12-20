package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Sends the module's emails in the landlord's name, with a plain-text part, a reply address that reaches the landlord, and a log row for
 * every attempt. Sends are synchronous so the log says what really happened. Reminders are sent once: the log row is the lock.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PropertyMailer {

    public static final String REMINDER = "REMINDER", NOTICE = "NOTICE", STATEMENT = "STATEMENT", DIGEST = "DIGEST", CPA_ALERT = "CPA_ALERT";

    private final EmailService email;
    private final JdbcTemplate jdbc;
    private final TenantFacade tenantFacade;

    public enum Outcome { SENT, SKIPPED, FAILED }

    public String fromName(TenantId tenantId) {
        return tenantFacade.findTenantDetails(tenantId).map(TenantDetails::companyName).filter(n -> n != null && !n.isBlank()).orElse("Your landlord");
    }

    public String replyTo(TenantId tenantId) {
        List<String> r = jdbc.query("SELECT reply_to_email FROM property_settings WHERE tenant_id = ?", (rs, i) -> rs.getString(1), tenantId.getValue());
        if (!r.isEmpty() && r.get(0) != null && !r.get(0).isBlank()) return r.get(0).trim();
        return tenantFacade.findTenantDetails(tenantId).map(TenantDetails::email).orElse(null);
    }

    /** Where staff alerts go: the address set in the module settings, else the account email. */
    public String staffAddress(TenantId tenantId) {
        List<String> r = jdbc.query("SELECT notify_email FROM property_settings WHERE tenant_id = ?", (rs, i) -> rs.getString(1), tenantId.getValue());
        if (!r.isEmpty() && r.get(0) != null && !r.get(0).isBlank()) return r.get(0).trim();
        return tenantFacade.findTenantDetails(tenantId).map(TenantDetails::email).orElse(null);
    }

    public Outcome send(TenantId tenantId, UUID leaseId, String kind, UUID refId, Integer step, String to, String subject, String html,
                        List<EmailService.Attachment> attachments) {
        if (to == null || to.isBlank()) return Outcome.SKIPPED;
        boolean once = REMINDER.equals(kind) || CPA_ALERT.equals(kind);
        if (once && refId != null && already(kind, refId, step)) return Outcome.SKIPPED;
        String error = null;
        try {
            email.sendMessageNow(new EmailService.Outgoing(to.trim(), subject, html, PropertyEmailText.toText(html), fromName(tenantId), replyTo(tenantId),
                    attachments == null ? List.of() : attachments, List.of()));
        } catch (Exception e) {
            error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.error("[Property] Email to {} failed: {}", to, error, e);
        }
        try {
            jdbc.update("INSERT INTO lease_messages (tenant_id, lease_id, kind, ref_id, step, to_email, subject, status, error) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    tenantId.getValue(), leaseId, kind, refId, step, to.trim(), cut(subject, 300), error == null ? "SENT" : "FAILED", error == null ? null : cut(error, 300));
        } catch (DuplicateKeyException dup) {
            return Outcome.SKIPPED;    // another node logged the same reminder first
        }
        return error == null ? Outcome.SENT : Outcome.FAILED;
    }

    private boolean already(String kind, UUID refId, Integer step) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM lease_messages WHERE kind = ? AND ref_id = ? AND step IS NOT DISTINCT FROM ? AND status = 'SENT'",
                Integer.class, kind, refId, step);
        return n != null && n > 0;
    }

    private static String cut(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n); }
}
