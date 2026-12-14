package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyBooking;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyClient;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyInvoice;
import za.co.handyflow.platform.bookingagency.domain.model.InvoiceRules;
import za.co.handyflow.platform.bookingagency.domain.model.NudgeRules;
import za.co.handyflow.platform.bookingagency.domain.model.ReminderRules;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyBookingRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyClientRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyInvoiceRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyOfferingRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyResourceRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Sends one reminder at a time, each in its own transaction. The reminder is taken first with a single UPDATE that only one caller can win,
 * so two servers running the sweep at once, or a rerun, can never send the same reminder twice. If the email then fails to send it is logged
 * and not retried: a missed reminder is better than a repeated one.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingAgencyReminderService {

    private final BookAgencyBookingRepository bookingRepo;
    private final BookAgencyInvoiceRepository invoiceRepo;
    private final BookAgencyClientRepository clientRepo;
    private final BookAgencyOfferingRepository offeringRepo;
    private final BookAgencyResourceRepository resourceRepo;
    private final AgencyDocumentService documents;
    private final AgencyMailer mailer;

    /** Returns true when a reminder was taken and handed to the mailer. */
    @Transactional
    public boolean remindBooking(UUID bookingId, Instant now) {
        BookAgencyBooking b = bookingRepo.findById(bookingId).orElse(null);
        if (b == null) return false;
        BookAgencyClient client = clientRepo.findActiveById(b.getTenantId(), b.getClientId()).orElse(null);
        if (client == null) return false;
        if (!client.isCustomerReminders()) return false;
        if (!ReminderRules.bookingDue(b.getStatus(), b.getCustomerEmail(), b.getReminderSentAt(), b.getStartDatetime(), b.getCreatedAt(), client.getTimezone(), now)) return false;
        String offering = offeringRepo.findByTenantAndId(b.getTenantId(), b.getOfferingId()).map(o -> o.getName()).orElse("Your appointment");
        String resource = b.getResourceId() == null ? null : resourceRepo.findByTenantAndId(b.getTenantId(), b.getResourceId()).map(r -> r.getName()).orElse(null);
        if (bookingRepo.claimReminder(bookingId, now) == 0) return false;
        mailer.bookingReminder(client, b, resource, offering);
        return true;
    }

    /** Nudges the client about a booking still waiting for approval. Returns true when the nudge was taken and handed to the mailer. */
    @Transactional
    public boolean nudgeApproval(UUID bookingId, Instant now) {
        BookAgencyBooking b = bookingRepo.findById(bookingId).orElse(null);
        if (b == null) return false;
        BookAgencyClient client = clientRepo.findActiveById(b.getTenantId(), b.getClientId()).orElse(null);
        if (client == null || client.getContactEmail() == null || client.getContactEmail().isBlank()) return false;
        if (!NudgeRules.due(b.getStatus(), b.getApprovalNudgeCount(), b.getCreatedAt(), b.getApprovalNudgedAt(), b.getStartDatetime(), client.getTimezone(), now)) return false;
        String offering = offeringRepo.findByTenantAndId(b.getTenantId(), b.getOfferingId()).map(o -> o.getName()).orElse("Appointment");
        if (bookingRepo.claimNudge(bookingId, b.getApprovalNudgeCount(), now) == 0) return false;
        mailer.approvalNudge(client, b, offering, documents.identity(TenantId.of(b.getTenantId())));
        return true;
    }

    /** Returns true when a reminder was taken and handed to the mailer. A client with no contact email is skipped and not counted. */
    @Transactional
    public boolean remindInvoice(UUID invoiceId, LocalDate today, Instant now) {
        BookAgencyInvoice inv = invoiceRepo.findById(invoiceId).orElse(null);
        if (inv == null) return false;
        LocalDate last = inv.getLastReminderAt() == null ? null : inv.getLastReminderAt().atZone(ReminderRules.SA).toLocalDate();
        if (!ReminderRules.invoiceDue(inv.getStatus(), inv.getTotal().subtract(inv.getCreditedAmount()), inv.getAmountPaid(), inv.getDueDate(), inv.getReminderCount(), last, today)) return false;
        BookAgencyClient client = clientRepo.findActiveById(inv.getTenantId(), inv.getClientId()).orElse(null);
        if (client == null || client.getContactEmail() == null || client.getContactEmail().isBlank()) return false;
        int stage = ReminderRules.stage(inv.getReminderCount());
        if (invoiceRepo.claimReminder(invoiceId, inv.getReminderCount(), now) == 0) return false;
        TenantId tenant = TenantId.of(inv.getTenantId());
        byte[] pdf = null;
        try { pdf = documents.invoicePdf(tenant, invoiceId); }
        catch (RuntimeException e) { log.error("Could not make the PDF for the reminder of invoice {}: {}", inv.getInvoiceNumber(), e.getMessage(), e); }
        mailer.invoiceReminder(stage, client, inv, documents.identity(tenant), Math.max(0, InvoiceRules.daysOverdue(inv.getDueDate(), today)), pdf);
        return true;
    }
}
