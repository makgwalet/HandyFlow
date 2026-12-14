package za.co.handyflow.platform.contracting.application.internal;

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
 * Contract emails go out as the company: its name, colour and logo, the sender "Company via HandyFlow", replies to the company.
 * Mail to the other side also carries the company's signature. If the company cannot be found, a plain HandyFlow layout is used
 * rather than losing the email.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContractMailer {

    private static final String LOGO_CID = "company-logo";

    private final TenantFacade tenantFacade;
    private final TenantEmailBrandingFacade signatures;
    private final EmailService emailService;

    /** Optional so a unit test can build the mailer without a database; without it mail is sent straight away, once, as before. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ContractEmailOutbox outbox;

    public void send(TenantId tenantId, String to, String subject, Content content, boolean withSignature, String filename, byte[] pdf) {
        send(tenantId, null, to, subject, content, withSignature, filename, pdf);
    }

    /** Queues the email (with retries) against this contract, so its delivery shows on the contract. */
    public void send(TenantId tenantId, java.util.UUID contractId, String to, String subject, Content content, boolean withSignature, String filename, byte[] pdf) {
        if (to == null || to.isBlank()) return;
        try {
            var out = tenantFacade.findTenantDetails(tenantId).map(t -> {
                String name = t.companyName();
                DocumentBranding doc = DocumentBranding.of(name, tenantFacade.findBrandColor(tenantId).orElse(null), t.logoUrl(), null, true);
                InlineLogo logo = InlineLogo.parse(doc.logoDataUri());
                String contact = Stream.of(t.phone(), t.email()).filter(s -> s != null && !s.isBlank()).reduce((a, b) -> a + " · " + b).orElse("");
                String reply = SenderIdentity.replyTo(t.email(), t.billingEmail());
                Brand brand = new Brand(name, doc.accent(), logo == null ? null : LOGO_CID,
                        withSignature ? signatures.renderSignatureHtml(tenantId) : "", reply, contact);
                List<EmailService.InlineImage> inline = logo == null ? List.of()
                        : List.of(new EmailService.InlineImage(LOGO_CID, logo.bytes(), logo.contentType()));
                List<EmailService.Attachment> files = pdf == null ? List.of()
                        : List.of(new EmailService.Attachment(filename == null ? "contract.pdf" : filename, pdf, "application/pdf"));
                return new EmailService.Outgoing(to.trim(), SenderIdentity.subject(subject), CustomerEmail.html(brand, content),
                        CustomerEmail.text(brand, content), SenderIdentity.displayName(name, "HandyFlow"), reply, files, inline);
            });
            if (out.isPresent()) { deliver(tenantId, contractId, out.get()); return; }
            log.warn("Contract email to={}: tenant {} not found, sending with the plain layout", to, tenantId);
        } catch (RuntimeException e) {
            log.error("Contract email to={} could not be branded ({}), sending with the plain layout", to, e.getMessage());
        }
        plain(tenantId, contractId, to, subject, content, filename, pdf);
    }

    private void plain(TenantId tenantId, java.util.UUID contractId, String to, String subject, Content content, String filename, byte[] pdf) {
        String html = CustomerEmail.html(new Brand(null, null, null, "", null, ""), content);
        List<EmailService.Attachment> files = pdf == null ? List.of()
                : List.of(new EmailService.Attachment(filename == null ? "contract.pdf" : filename, pdf, "application/pdf"));
        deliver(tenantId, contractId, new EmailService.Outgoing(to.trim(), SenderIdentity.subject(subject), html, null, null, null, files, List.of()));
    }

    /**
     * Queued when the outbox is there, so a mail server that is down only delays the email. An address that cannot be used is dropped. If
     * the queue itself cannot be written, the email is sent once straight away, as it was before the outbox, rather than lost.
     */
    private void deliver(TenantId tenantId, java.util.UUID contractId, EmailService.Outgoing out) {
        if (outbox != null) {
            try {
                outbox.enqueue(tenantId, contractId, out);
                return;
            } catch (RuntimeException e) {
                log.error("Contract email to={} could not be queued ({}), sending it once now", out.to(), e.getMessage());
            }
        }
        emailService.sendMessage(out);
    }
}
