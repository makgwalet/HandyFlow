package za.co.handyflow.platform.shared;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${notifications.email.from-address}")
    private String fromAddress;

    @Value("${notifications.email.from-name:HandyFlow}")
    private String fromName;

    /**
     * FIXED: was plain @Async with no qualifier. With multiple TaskExecutor
     * beans in the context (notificationExecutor being one of them),
     * unqualified @Async only binds to a bean literally named "taskExecutor" —
     * since ours is "notificationExecutor", this method was silently falling
     * back to Spring's default SimpleAsyncTaskExecutor, which spawns a brand
     * new unbounded OS thread per call. That's precisely the failure mode
     * NotificationAsyncConfig's bounded pool was built to prevent, and it's
     * the likely mechanism behind the ~20-email burst that hit Gmail's rate
     * limit in dev — each one probably got its own unmanaged thread instead
     * of queuing through the bounded pool.
     */
    @Async("notificationExecutor")
    public void send(String to, String subject, String htmlBody) {
        if (nowhere(to)) return;
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromAddress, fromName);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlBody, true);
            mailSender.send(message);
            log.info("Email sent to={} subject={}", to, subject);
        } catch (Exception e) {
            log.error("Failed to send email to={} subject={}: {}", to, subject, e.getMessage());
        }
    }

    /**
     * CHANGED: was synchronous and RETHREW on failure. Every caller
     * (QuoteService.sendQuote, convertToInvoice, InvoicingScheduler's
     * spawnInvoiceForSchedule, InvoiceService.recordPayment) wrapped this in
     * try/catch specifically because of that — an SMTP failure must never
     * roll back a quote/invoice/payment that had already been saved
     * successfully to the database.
     *
     * Making this @Async moves the SMTP round-trip (and now, PDF-attachment
     * assembly) off the request thread — the actual performance goal. But
     * async + rethrow would have silently broken every existing try/catch:
     * an exception thrown here now happens on a pool thread, which never
     * reaches the caller's catch block at all. So this catches and logs
     * internally instead, exactly like send() above, rather than
     * propagating outward to a thread nobody is watching.
     *
     * Practical effect on callers: their try/catch around this call is no
     * longer load-bearing for the EMAIL SEND itself (that failure path is
     * now fully self-contained here) — but it's still worth keeping if it
     * also wraps synchronous PDF generation, which can still legitimately
     * throw before this method is ever reached.
     */
    @Async("notificationExecutor")
    public void sendWithAttachment(String to, String subject, String htmlBody,
                                   String attachmentName, byte[] pdfBytes) {
        if (nowhere(to)) return;
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromAddress, fromName);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlBody, true);
            helper.addAttachment(attachmentName, new ByteArrayResource(pdfBytes), "application/pdf");
            mailSender.send(message);
            log.info("Sent email with attachment to={} subject={} attachment={}", to, subject, attachmentName);
        } catch (Exception e) {
            log.error("Failed to send email with attachment to={}: {}", to, e.getMessage(), e);
        }
    }

    /** One file on an email: the name shown, the bytes and the content type. */
    public record Attachment(String name, byte[] content, String contentType) {}

    /**
     * Several attachments with their own content types (the single-PDF method above cannot do this).
     * Async and self-contained like {@link #sendWithAttachment}: a failure is logged, never thrown at a
     * thread nobody is watching.
     */
    @Async("notificationExecutor")
    public void sendWithAttachments(String to, String subject, String htmlBody, java.util.List<Attachment> attachments) {
        if (nowhere(to)) return;
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromAddress, fromName);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlBody, true);
            for (Attachment a : attachments) {
                helper.addAttachment(a.name(), new ByteArrayResource(a.content()), a.contentType());
            }
            mailSender.send(message);
            log.info("Sent email with {} attachment(s) to={} subject={}", attachments.size(), to, subject);
        } catch (Exception e) {
            log.error("Failed to send email with attachments to={}: {}", to, e.getMessage(), e);
        }
    }

    /**
     * Sends now, on the calling thread, and throws if it fails. For senders that keep their own record of delivery and retry (the recruiter
     * outbox); everyone else keeps using {@link #send} and {@link #sendWithAttachment}, which log a failure and carry on.
     */
    public void sendNow(String to, String subject, String htmlBody, String attachmentName, byte[] pdfBytes) throws Exception {
        if (nowhere(to)) return;
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(fromAddress, fromName);
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(htmlBody, true);
        if (attachmentName != null && pdfBytes != null) helper.addAttachment(attachmentName, new ByteArrayResource(pdfBytes), "application/pdf");
        mailSender.send(message);
        log.info("Email sent to={} subject={}", to, subject);
    }

    /** An image shown inside the email body, referred to as {@code cid:<cid>}. */
    public record InlineImage(String cid, byte[] content, String contentType) {}

    /**
     * A finished customer email: HTML and a plain-text alternative, the sender name shown, where replies go, files and inline images.
     * {@code fromName} and {@code replyTo} may be null (the platform defaults apply).
     */
    public record Outgoing(String to, String subject, String html, String text, String fromName, String replyTo,
                           java.util.List<Attachment> attachments, java.util.List<InlineImage> inline) {
        public Outgoing {
            attachments = attachments == null ? java.util.List.of() : java.util.List.copyOf(attachments);
            inline = inline == null ? java.util.List.of() : java.util.List.copyOf(inline);
        }
    }

    private MimeMessage build(Outgoing o) throws Exception {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        helper.setFrom(fromAddress, o.fromName() == null || o.fromName().isBlank() ? fromName : o.fromName());
        if (o.replyTo() != null && !o.replyTo().isBlank()) helper.setReplyTo(o.replyTo());
        helper.setTo(o.to());
        helper.setSubject(o.subject());
        if (o.text() != null && !o.text().isBlank()) helper.setText(o.text(), o.html()); else helper.setText(o.html(), true);
        for (InlineImage i : o.inline()) helper.addInline(i.cid(), new ByteArrayResource(i.content()), i.contentType());
        for (Attachment a : o.attachments()) helper.addAttachment(a.name(), new ByteArrayResource(a.content()), a.contentType());
        return message;
    }

    /** Sends a finished customer email in the background; a failure is logged (the caller has already saved its own work). */
    @Async("notificationExecutor")
    public void sendMessage(Outgoing o) {
        if (nowhere(o.to())) return;
        try {
            mailSender.send(build(o));
            log.info("Email sent to={} subject={}", o.to(), o.subject());
        } catch (Exception e) {
            log.error("Failed to send email to={} subject={}: {}", o.to(), o.subject(), e.getMessage());
        }
    }

    /** Sends a finished customer email now and throws if it fails, for the person who pressed "Email". */
    public void sendMessageNow(Outgoing o) throws Exception {
        if (nowhere(o.to())) return;
        mailSender.send(build(o));
        log.info("Email sent to={} subject={}", o.to(), o.subject());
    }

    /** Field workers have a made-up address ending in .invalid (V1532). Trying to send there only hurts the reputation of the sender. */
    static boolean nowhere(String to) { return to != null && to.trim().toLowerCase(java.util.Locale.ROOT).endsWith(".invalid"); }
}
