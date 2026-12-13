package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantEmailBrandingFacade;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.email.CustomerEmail;
import za.co.handyflow.platform.shared.email.CustomerEmail.Brand;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;
import za.co.handyflow.platform.shared.email.InlineLogo;
import za.co.handyflow.platform.shared.email.SenderIdentity;

import java.util.List;
import java.util.stream.Stream;

/**
 * Every Projects email goes out as the company: its name, colour, logo and contact line, sender "Company via HandyFlow", replies to the
 * company's own address. Client-facing emails also carry the company's signature.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProjectsMailer {

    private static final String LOGO_CID = "company-logo";

    private final TenantFacade tenantFacade;
    private final TenantEmailBrandingFacade signatures;
    private final EmailService emailService;

    public String companyName(TenantId tenantId) {
        return tenantFacade.findTenantDetails(tenantId).map(t -> t.companyName()).filter(n -> n != null && !n.isBlank()).orElse("Your contractor");
    }

    /** Sends now (the email service sends in the background). False when there is nobody to send to or the company is unknown. */
    public boolean send(TenantId tenantId, String to, String subject, Content content, boolean withSignature) {
        if (to == null || to.isBlank()) return false;
        try {
            var out = tenantFacade.findTenantDetails(tenantId).map(t -> {
                String name = t.companyName();
                DocumentBranding doc = DocumentBranding.of(name, tenantFacade.findBrandColor(tenantId).orElse(null), t.logoUrl(), null, true);
                InlineLogo logo = InlineLogo.parse(doc.logoDataUri());
                String contact = Stream.of(t.phone(), t.email()).filter(s -> s != null && !s.isBlank()).reduce((a, b) -> a + " · " + b).orElse("");
                String reply = SenderIdentity.replyTo(t.email(), t.billingEmail(), t.email());
                Brand brand = new Brand(name, doc.accent(), logo == null ? null : LOGO_CID,
                        withSignature ? signatures.renderSignatureHtml(tenantId) : "", reply, contact);
                List<EmailService.InlineImage> inline = logo == null ? List.of()
                        : List.of(new EmailService.InlineImage(LOGO_CID, logo.bytes(), logo.contentType()));
                return new EmailService.Outgoing(to.trim(), SenderIdentity.subject(subject), CustomerEmail.html(brand, content),
                        CustomerEmail.text(brand, content), SenderIdentity.displayName(name, "HandyFlow"), reply, List.of(), inline);
            });
            if (out.isEmpty()) { log.warn("Projects email to={} not sent: tenant {} not found", to, tenantId); return false; }
            emailService.sendMessage(out.get());
            return true;
        } catch (RuntimeException e) {
            log.error("Projects email to={} failed: {}", to, e.getMessage());
            return false;
        }
    }
}
