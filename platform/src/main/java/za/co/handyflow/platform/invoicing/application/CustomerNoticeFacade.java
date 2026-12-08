package za.co.handyflow.platform.invoicing.application;

import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.email.CustomerEmail;

/**
 * Lets another module send a plain notice (an invite, a reminder) to a company's customer, branded as that company: its name, colour, logo and
 * signature, replies to its accounts address. The email is queued in the caller's transaction, so it exists only if the change that caused it was
 * saved, and a failed send is retried.
 */
public interface CustomerNoticeFacade {

    /** Returns false (and queues nothing) when the company cannot be found or the address is unusable. */
    boolean send(TenantId tenantId, String to, String subject, CustomerEmail.Content content);

    /** As {@link #send}, with files attached (a purchase order, say). Returns false (and queues nothing) when the company or the address cannot be used. */
    boolean sendWithFiles(TenantId tenantId, String to, String subject, CustomerEmail.Content content, java.util.List<EmailService.Attachment> files);

    /** The company name as its customers know it, or null when the company cannot be found. */
    String companyName(TenantId tenantId);
}
