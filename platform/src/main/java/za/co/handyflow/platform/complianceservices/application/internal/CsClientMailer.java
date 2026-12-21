package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.invoicing.application.CustomerNoticeFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;

/**
 * Sends a client-facing email branded as the practice (its name, colour, logo and signature, replies to its accounts address), queued with
 * retries. Says false when the practice or the address cannot be used, so the caller can fall back to the plain platform email.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CsClientMailer {

    private final CustomerNoticeFacade notices;

    /** The practice's name as its clients know it, or null. */
    public String practiceName(TenantId tenantId) {
        try { return notices.companyName(tenantId); }
        catch (RuntimeException e) { log.warn("[ComplianceServices] could not read the practice name: {}", e.getMessage()); return null; }
    }

    public boolean send(TenantId tenantId, String to, String subject, Content content) {
        try { return notices.send(tenantId, to, subject, content); }
        catch (RuntimeException e) { log.warn("[ComplianceServices] branded email to {} failed: {}", to, e.getMessage()); return false; }
    }
}
