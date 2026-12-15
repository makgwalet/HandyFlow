package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import za.co.handyflow.platform.bookingagency.domain.model.AgencyEmailText;
import za.co.handyflow.platform.bookingagency.domain.model.AgencyEmailText.Kind;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyBooking;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyClient;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyCreditNote;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyInvoice;
import za.co.handyflow.platform.bookingagency.domain.model.CalendarInvite;
import za.co.handyflow.platform.bookingagency.domain.model.SelfServiceRules;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyBookingRepository;
import za.co.handyflow.platform.shared.EmailService;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * Sends the emails of this module. Mail goes out only after the database change has been saved, so a booking that fails to save
 * never sends a confirmation. A failed send is logged and never breaks the booking or the invoice.
 * Booking emails are sent in the client business's name with replies going to the client's contact email (decision D2).
 * Invoice emails are sent in the agency's name with replies going to the agency.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgencyMailer {

    private final EmailService emailService;
    private final BookAgencyBookingRepository bookingRepo;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl = "http://localhost:5173";

    /**
     * The customer's private link to move or cancel their booking, or null when the client has switched it off or no key could be stored.
     * The key is made the first time it is needed and kept. It is stored with a direct UPDATE (not through the booking object) because the
     * reminder job's earlier UPDATE clears the session, which would lose a key set on the object; the pending insert is flushed first so a
     * booking made a moment ago is found. A failure here never stops the email: it goes without the link.
     */
    String manageLink(BookAgencyClient client, BookAgencyBooking b) {
        if (!client.isCustomerSelfService()) return null;
        try {
            String token = b.getManageToken();
            if (token == null) {
                bookingRepo.flush();
                bookingRepo.setManageTokenIfAbsent(b.getId(), SelfServiceRules.newToken());
                token = bookingRepo.manageTokenOf(b.getId()).orElse(null);
                if (token != null) b.adoptManageToken(token);
            }
            return token == null ? null : frontendUrl.replaceAll("/+$", "") + "/booking/" + token;
        } catch (RuntimeException e) {
            log.warn("Could not make a manage link for booking {}: {}", b.getId(), e.getMessage());
            return null;
        }
    }

    /** Tells the customer about a booking. Does nothing when the booking has no email address. */
    public void booking(Kind kind, BookAgencyClient client, BookAgencyBooking b, String resourceName, String offeringName) {
        if (b.getCustomerEmail() == null || b.getCustomerEmail().isBlank()) return;
        boolean cancelled = kind == Kind.CANCELLED;
        var mail = AgencyEmailText.booking(kind, client.getTradingName(), client.getContactPhone(), b.getCustomerName(), offeringName, resourceName,
                b.getStartDatetime(), b.getBookingNumber(), b.getCancelReason(), true, cancelled ? null : manageLink(client, b));
        String ics = CalendarInvite.build(b.getId().toString(), offeringName + " at " + client.getTradingName(), client.getTradingName(),
                "Booking " + b.getBookingNumber() + (resourceName != null ? " with " + resourceName : ""),
                b.getStartDatetime(), b.getEndDatetime(), client.getTimezone(), cancelled, b.getRescheduledCount() + (cancelled ? 1 : 0),
                LocalDateTime.now(ZoneOffset.UTC));
        List<EmailService.Attachment> files = new ArrayList<>();
        files.add(new EmailService.Attachment("booking.ics", ics.getBytes(StandardCharsets.UTF_8), "text/calendar; charset=UTF-8; method=" + (cancelled ? "CANCEL" : "PUBLISH")));
        var out = new EmailService.Outgoing(b.getCustomerEmail(), mail.subject(), mail.html(), mail.text(), client.getTradingName(), client.getContactEmail(), files, null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** Sends the invoice to the client's contact. The PDF may be null if it could not be made; the email then does not claim one. */
    public void invoice(BookAgencyClient client, BookAgencyInvoice inv, AgencyDocumentService.AgencyIdentity agency, byte[] pdf) {
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) return;
        String bank = agency.bankLine();
        var mail = AgencyEmailText.invoice(agency.name(), agency.email(), client.getTradingName(), client.getContactName(), inv.getInvoiceNumber(),
                inv.getTotal(), inv.getDueDate(), pdf != null, bank);
        List<EmailService.Attachment> files = pdf == null ? List.of()
                : List.of(new EmailService.Attachment(AgencyDocumentService.fileName("Invoice", inv.getInvoiceNumber()), pdf, "application/pdf"));
        var out = new EmailService.Outgoing(client.getContactEmail(), mail.subject(), mail.html(), mail.text(), agency.name(), agency.email(), files, null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** The statement, attached as a PDF, to the client's contact. Sent after the surrounding transaction commits. */
    public void statement(BookAgencyClient client, AgencyDocumentService.AgencyIdentity agency, java.math.BigDecimal owing, java.time.LocalDate asOf, long overdueCount, byte[] pdf) {
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) return;
        var mail = AgencyEmailText.statement(agency.name(), agency.email(), client.getTradingName(), client.getContactName(), owing, asOf, overdueCount, pdf != null, agency.bankLine());
        List<EmailService.Attachment> files = pdf == null ? List.of()
                : List.of(new EmailService.Attachment(AgencyDocumentService.fileName("Statement", client.getTradingName()), pdf, "application/pdf"));
        var out = new EmailService.Outgoing(client.getContactEmail(), mail.subject(), mail.html(), mail.text(), agency.name(), agency.email(), files, null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** Emails a taken message to the client's contact, in the agency's name. Returns false when the client has no contact email (nothing is sent). */
    public boolean message(BookAgencyClient client, AgencyDocumentService.AgencyIdentity agency, String callerName, String phone, String email,
                           String body, boolean urgent, java.time.Instant takenAt, int nudgeNumber) {
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) return false;
        var mail = AgencyEmailText.message(agency.name(), client.getTradingName(), client.getContactName(), callerName, phone, email, body, urgent,
                LocalDateTime.ofInstant(takenAt, za.co.handyflow.platform.bookingagency.domain.model.ReminderRules.zone(client.getTimezone())), nudgeNumber);
        var out = new EmailService.Outgoing(client.getContactEmail(), mail.subject(), mail.html(), mail.text(), agency.name(), agency.email(), List.of(), null);
        afterCommit(() -> emailService.sendMessage(out));
        return true;
    }

    /** Asks the client's contact to approve the rulebook. Returns false when the client has no contact email (nothing is sent). */
    public boolean rulebookRequest(BookAgencyClient client, AgencyDocumentService.AgencyIdentity agency, int version) {
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) return false;
        var mail = AgencyEmailText.rulebookRequest(agency.name(), client.getTradingName(), client.getContactName(), version);
        var out = new EmailService.Outgoing(client.getContactEmail(), mail.subject(), mail.html(), mail.text(), agency.name(), agency.email(), List.of(), null);
        afterCommit(() -> emailService.sendMessage(out));
        return true;
    }

    /** Tells the agency (its own address) that the client approved or asked for changes. */
    public void rulebookDecision(BookAgencyClient client, AgencyDocumentService.AgencyIdentity agency, int version, boolean approved, String decidedBy, String comment) {
        if (agency.email() == null || agency.email().isBlank()) return;
        var mail = AgencyEmailText.rulebookDecision(client.getTradingName(), version, approved, decidedBy, comment);
        var out = new EmailService.Outgoing(agency.email(), mail.subject(), mail.html(), mail.text(), "HandyFlow", null, List.of(), null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** Tells the agency that a client asked to cancel or move a booking. Goes to the agency's own address. */
    public void changeRequest(BookAgencyClient client, BookAgencyBooking b, String offeringName, AgencyDocumentService.AgencyIdentity agency, boolean cancel) {
        if (agency.email() == null || agency.email().isBlank()) return;
        var mail = AgencyEmailText.changeRequest(client.getTradingName(), b.getCustomerName(), offeringName, b.getStartDatetime(), b.getBookingNumber(), cancel, b.getChangeRequestNote(), b.getChangeRequestedBy());
        var out = new EmailService.Outgoing(agency.email(), mail.subject(), mail.html(), mail.text(), "HandyFlow", null, List.of(), null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** Sends a credit note, with its PDF, to the client's contact. */
    public void creditNote(BookAgencyClient client, BookAgencyCreditNote note, String invoiceNumber, AgencyDocumentService.AgencyIdentity agency, byte[] pdf) {
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) return;
        var mail = AgencyEmailText.creditNote(agency.name(), agency.email(), client.getTradingName(), client.getContactName(), note.getCreditNumber(), invoiceNumber, note.getTotal(), pdf != null);
        List<EmailService.Attachment> files = pdf == null ? List.of()
                : List.of(new EmailService.Attachment(AgencyDocumentService.fileName("Credit note", note.getCreditNumber()), pdf, "application/pdf"));
        var out = new EmailService.Outgoing(client.getContactEmail(), mail.subject(), mail.html(), mail.text(), agency.name(), agency.email(), files, null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** Tells the client's contact that a booking is waiting for their approval. */
    public void approvalRequest(BookAgencyClient client, BookAgencyBooking b, String offeringName, AgencyDocumentService.AgencyIdentity agency) {
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) return;
        var mail = AgencyEmailText.approvalRequest(agency.name(), client.getTradingName(), client.getContactName(), b.getCustomerName(), offeringName, b.getStartDatetime(), b.getBookingNumber());
        var out = new EmailService.Outgoing(client.getContactEmail(), mail.subject(), mail.html(), mail.text(), agency.name(), agency.email(), List.of(), null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** A second (or third) ask for a booking the client has not answered. */
    public void approvalNudge(BookAgencyClient client, BookAgencyBooking b, String offeringName, AgencyDocumentService.AgencyIdentity agency) {
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) return;
        var mail = AgencyEmailText.approvalNudge(agency.name(), client.getTradingName(), client.getContactName(), b.getCustomerName(), offeringName, b.getStartDatetime(), b.getBookingNumber());
        var out = new EmailService.Outgoing(client.getContactEmail(), mail.subject(), mail.html(), mail.text(), agency.name(), agency.email(), List.of(), null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** Tells the client's contact that a customer moved or cancelled their own booking. {@code was} is the old time of a move. */
    public void customerChanged(BookAgencyClient client, BookAgencyBooking b, String offeringName, AgencyDocumentService.AgencyIdentity agency, boolean cancelled,
                                java.time.LocalDateTime was, String note) {
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) return;
        var mail = AgencyEmailText.customerChange(agency.name(), client.getTradingName(), client.getContactName(), b.getCustomerName(), offeringName,
                b.getStartDatetime(), b.getBookingNumber(), cancelled, was, note);
        var out = new EmailService.Outgoing(client.getContactEmail(), mail.subject(), mail.html(), mail.text(), agency.name(), agency.email(), List.of(), null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** The reminder before a booking. It goes out after the transaction that took the reminder commits. */
    public void bookingReminder(BookAgencyClient client, BookAgencyBooking b, String resourceName, String offeringName) {
        if (b.getCustomerEmail() == null || b.getCustomerEmail().isBlank()) return;
        var mail = AgencyEmailText.bookingReminder(client.getTradingName(), client.getContactPhone(), b.getCustomerName(), offeringName, resourceName,
                b.getStartDatetime(), b.getBookingNumber(), manageLink(client, b));
        var out = new EmailService.Outgoing(b.getCustomerEmail(), mail.subject(), mail.html(), mail.text(), client.getTradingName(), client.getContactEmail(), List.of(), null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    /** The reminder about an unpaid invoice, with the invoice attached again when it could be made. */
    public void invoiceReminder(int stage, BookAgencyClient client, BookAgencyInvoice inv, AgencyDocumentService.AgencyIdentity agency, long daysOverdue, byte[] pdf) {
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) return;
        var mail = AgencyEmailText.invoiceReminder(stage, agency.name(), agency.email(), client.getTradingName(), client.getContactName(), inv.getInvoiceNumber(),
                inv.balance(), inv.getDueDate(), daysOverdue, pdf != null, agency.bankLine());
        List<EmailService.Attachment> files = pdf == null ? List.of()
                : List.of(new EmailService.Attachment(AgencyDocumentService.fileName("Invoice", inv.getInvoiceNumber()), pdf, "application/pdf"));
        var out = new EmailService.Outgoing(client.getContactEmail(), mail.subject(), mail.html(), mail.text(), agency.name(), agency.email(), files, null);
        afterCommit(() -> emailService.sendMessage(out));
    }

    private void afterCommit(Runnable send) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { run(send); }
            });
        } else {
            run(send);
        }
    }

    private void run(Runnable send) {
        try { send.run(); } catch (RuntimeException e) { log.error("Booking agency email failed: {}", e.getMessage(), e); }
    }
}
