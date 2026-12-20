package za.co.handyflow.platform.supplychain.application.internal;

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
 * SC-5: mail to a supplier goes out as the company: its name, colour and logo, "Company via HandyFlow" as sender, replies to the
 * company, its signature. If the company cannot be found a plain layout is used rather than losing the email.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScmMailer {

    private static final String LOGO_CID = "company-logo";

    private final TenantFacade tenantFacade;
    private final TenantEmailBrandingFacade signatures;
    private final EmailService emailService;

    /** Sends in the background; never throws. {@code pdf} may be null. */
    public void sendToSupplier(TenantId tenantId, String to, String subject, Content content, String filename, byte[] pdf) {
        if (to == null || to.isBlank()) return;
        try {
            var out = tenantFacade.findTenantDetails(tenantId).map(t -> {
                String name = t.companyName();
                DocumentBranding doc = DocumentBranding.of(name, tenantFacade.findBrandColor(tenantId).orElse(null), t.logoUrl(), null, true);
                InlineLogo logo = InlineLogo.parse(doc.logoDataUri());
                String contact = Stream.of(t.phone(), t.email()).filter(s -> s != null && !s.isBlank()).reduce((a, b) -> a + " · " + b).orElse("");
                String reply = SenderIdentity.replyTo(t.email(), t.billingEmail());
                Brand brand = new Brand(name, doc.accent(), logo == null ? null : LOGO_CID, signatures.renderSignatureHtml(tenantId), reply, contact);
                List<EmailService.InlineImage> inline = logo == null ? List.of()
                        : List.of(new EmailService.InlineImage(LOGO_CID, logo.bytes(), logo.contentType()));
                List<EmailService.Attachment> files = pdf == null ? List.of()
                        : List.of(new EmailService.Attachment(filename == null ? "document.pdf" : filename, pdf, "application/pdf"));
                return new EmailService.Outgoing(to.trim(), SenderIdentity.subject(subject), CustomerEmail.html(brand, content),
                        CustomerEmail.text(brand, content), SenderIdentity.displayName(name, "HandyFlow"), reply, files, inline);
            });
            if (out.isPresent()) { emailService.sendMessage(out.get()); return; }
            log.warn("[SCM] Supplier email to={}: tenant {} not found, sending with the plain layout", to, tenantId);
        } catch (RuntimeException e) {
            log.error("[SCM] Supplier email to={} could not be branded ({}), sending with the plain layout", to, e.getMessage());
        }
        try {
            String html = CustomerEmail.html(new Brand(null, null, null, "", null, ""), content);
            List<EmailService.Attachment> files = pdf == null ? List.of()
                    : List.of(new EmailService.Attachment(filename == null ? "document.pdf" : filename, pdf, "application/pdf"));
            emailService.sendMessage(new EmailService.Outgoing(to.trim(), SenderIdentity.subject(subject), html, null, null, null, files, List.of()));
        } catch (RuntimeException e) {
            log.error("[SCM] Supplier email to={} failed: {}", to, e.getMessage());
        }
    }
}
