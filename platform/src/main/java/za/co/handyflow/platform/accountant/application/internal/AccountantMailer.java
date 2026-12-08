package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accountant.domain.model.AccountantProfile;
import za.co.handyflow.platform.accountant.domain.repository.AccountantProfileRepository;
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
 * Sends a practice's email to its own client as the practice: its name, colour, logo and signature, sender
 * "Firm via HandyFlow", and client replies going to the firm's contact address. Replaces the HandyFlow-branded
 * templates for everything a client reads.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccountantMailer {

    private static final String LOGO_CID = "firm-logo";

    private final TenantFacade tenantFacade;
    private final TenantEmailBrandingFacade signatures;
    private final AccountantProfileRepository profiles;
    private final EmailService emailService;

    public String firmName(TenantId tenantId) {
        return profiles.findByTenantId(tenantId).map(AccountantProfile::getFirmName)
                .or(() -> tenantFacade.findTenantDetails(tenantId).map(t -> t.companyName()))
                .orElse("Your accountant");
    }

    /** Sends now (the email service sends in the background). Returns false when there is nobody to send to. */
    public boolean send(TenantId tenantId, String to, String subject, Content content, List<EmailService.Attachment> files) {
        if (to == null || to.isBlank()) return false;
        Optional<EmailService.Outgoing> o = compose(tenantId, to, subject, content, files);
        if (o.isEmpty()) { log.warn("Client email to={} not sent: tenant {} not found", to, tenantId); return false; }
        try {
            emailService.sendMessage(o.get());
            return true;
        } catch (RuntimeException e) {
            log.error("Client email to={} failed: {}", to, e.getMessage());
            return false;
        }
    }

    Optional<EmailService.Outgoing> compose(TenantId tenantId, String to, String subject, Content content, List<EmailService.Attachment> files) {
        return tenantFacade.findTenantDetails(tenantId).map(t -> {
            AccountantProfile p = profiles.findByTenantId(tenantId).orElse(null);
            String name = p != null && p.getFirmName() != null ? p.getFirmName() : t.companyName();
            DocumentBranding doc = DocumentBranding.of(name, tenantFacade.findBrandColor(tenantId).orElse(null), t.logoUrl(), null, true);
            InlineLogo logo = InlineLogo.parse(doc.logoDataUri());
            String signature = signatures.renderSignatureHtml(tenantId);
            String phone = p != null && p.getContactPhone() != null ? p.getContactPhone() : t.phone();
            String mail = p != null && p.getContactEmail() != null ? p.getContactEmail() : t.email();
            String contact = Stream.of(phone, mail).filter(s -> s != null && !s.isBlank()).reduce((a, b) -> a + " · " + b).orElse("");
            String reply = SenderIdentity.replyTo(mail, t.billingEmail(), t.email());
            Brand brand = new Brand(name, doc.accent(), logo == null ? null : LOGO_CID, signature, reply, contact);
            List<EmailService.InlineImage> inline = logo == null ? List.of()
                    : List.of(new EmailService.InlineImage(LOGO_CID, logo.bytes(), logo.contentType()));
            return new EmailService.Outgoing(to.trim(), SenderIdentity.subject(subject), CustomerEmail.html(brand, content),
                    CustomerEmail.text(brand, content), SenderIdentity.displayName(name, "HandyFlow"), reply, files, inline);
        });
    }
}
