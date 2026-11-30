package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantDetails;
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
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Sends an email to a company's own customer, looking like it comes from that company: its name, colour, logo and signature, a sender
 * of "<Company> via HandyFlow", and replies going to the company's accounts address.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomerMailer {

    private static final String LOGO_CID = "company-logo";

    private final TenantFacade tenantFacade;
    private final TenantEmailBrandingFacade signatures;
    private final DocumentBrandingProvider brandingProvider;
    private final EmailService emailService;
    private final EmailOutboxService outbox;

    /** The company name as customers know it, or empty when the tenant cannot be found. */
    public Optional<String> companyName(TenantId tenantId) {
        return tenantFacade.findTenantDetails(tenantId).map(TenantDetails::companyName);
    }

    /**
     * Queues the email for sending. The queue row is written in the caller's transaction, so the email exists only if the change that caused it
     * was saved, and a failure is retried and shown on the document. Returns false (and queues nothing) when the tenant or the address is unusable.
     */
    public boolean send(TenantId tenantId, EmailOutboxService.DocRef ref, String to, String subject, Content content, List<EmailService.Attachment> files) {
        Optional<EmailService.Outgoing> o = compose(tenantId, to, subject, content, files);
        if (o.isEmpty()) {
            log.warn("Customer email to={} not sent: tenant {} not found", to, tenantId);
            return false;
        }
        return outbox.enqueue(tenantId, ref, o.get());
    }

    /** As above, for an email not tied to a document. */
    public boolean send(TenantId tenantId, String to, String subject, Content content, List<EmailService.Attachment> files) {
        return send(tenantId, EmailOutboxService.DocRef.NONE, to, subject, content, files);
    }

    /** Sends now and throws when it fails, for a person waiting on the result. How it went is also recorded on the document. */
    public void sendNow(TenantId tenantId, EmailOutboxService.DocRef ref, String to, String subject, Content content, List<EmailService.Attachment> files) throws Exception {
        EmailService.Outgoing o = compose(tenantId, to, subject, content, files)
                .orElseThrow(() -> new IllegalStateException("Company details not found"));
        try {
            emailService.sendMessageNow(o);
        } catch (Exception e) {
            record(tenantId, ref, o, e);
            throw e;
        }
        record(tenantId, ref, o, null);
    }

    /** The history row must never turn a sent email into a failure. */
    private void record(TenantId tenantId, EmailOutboxService.DocRef ref, EmailService.Outgoing o, Exception failure) {
        try {
            outbox.recordDirect(tenantId, ref, o.to(), o.subject(), failure);
        } catch (RuntimeException e) {
            log.warn("Email history not recorded for to={}: {}", o.to(), e.getMessage());
        }
    }

    Optional<EmailService.Outgoing> compose(TenantId tenantId, String to, String subject, Content content, List<EmailService.Attachment> files) {
        return tenantFacade.findTenantDetails(tenantId).map(t -> {
            DocumentBranding doc = brandingProvider.forTenant(t, tenantId);
            InlineLogo logo = InlineLogo.parse(doc.logoDataUri());
            String signature = signatures.renderSignatureHtml(tenantId);
            String contact = Stream.of(t.phone(), t.email()).filter(s -> s != null && !s.isBlank()).reduce((a, b) -> a + " · " + b).orElse("");
            String reply = SenderIdentity.replyTo(t.billingEmail(), t.email());
            Brand brand = new Brand(t.companyName(), doc.accent(), logo == null ? null : LOGO_CID, signature, reply, contact);
            List<EmailService.InlineImage> inline = logo == null ? List.of() : List.of(new EmailService.InlineImage(LOGO_CID, logo.bytes(), logo.contentType()));
            return new EmailService.Outgoing(to.trim(), SenderIdentity.subject(subject), CustomerEmail.html(brand, content), CustomerEmail.text(brand, content),
                    SenderIdentity.displayName(t.companyName(), "HandyFlow"), reply, files, inline);
        });
    }
}
