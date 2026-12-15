package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import za.co.handyflow.platform.bookings.domain.model.Booking;
import za.co.handyflow.platform.bookings.domain.model.BookingEmailText;
import za.co.handyflow.platform.bookings.domain.model.BookingEmailText.Kind;
import za.co.handyflow.platform.bookings.domain.model.BookingInvite;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Sends the emails to a business's customers, in the business's name: its name as the sender, its address for replies, its phone and
 * address in the text, and a calendar file with every booking email. Mail goes out after the surrounding transaction commits, so a
 * booking that rolls back never sends one, and a failure to send never undoes a booking.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingMailer {

    private final EmailService emailService;
    private final TenantFacade tenantFacade;
    private final BookingClock clock;

    @org.springframework.beans.factory.annotation.Value("${handyflow.frontend-url:https://app.handyflow.co.za}")
    private String frontendUrl = "https://app.handyflow.co.za";

    /**
     * @param pdf       the confirmation PDF to attach, or null
     * @param movedFrom for {@link Kind#RESCHEDULED}: where the booking was before, already written out, or null
     */
    public void send(TenantId tenantId, Booking b, Kind kind, String serviceName, String staffName, String reason, String movedFrom, byte[] pdf) {
        if (b.getClientEmail() == null || b.getClientEmail().isBlank()) return;
        try {
            BookingEmailText.Business biz = business(tenantId);
            LocalDateTime start = LocalDateTime.of(b.getBookingDate(), b.getStartTime());
            LocalDateTime end = b.getEndTime() != null && b.getEndTime().isAfter(b.getStartTime())
                    ? LocalDateTime.of(b.getBookingDate(), b.getEndTime())
                    : start.plusMinutes(b.getDurationMinutes());
            if (b.getEndTime() != null && b.getEndTime().equals(java.time.LocalTime.MIDNIGHT)) end = start.toLocalDate().plusDays(1).atStartOfDay();
            var facts = new BookingEmailText.Facts(b.getClientName(), serviceName, staffName, start, end, b.getBookingNumber(), b.getPrice());

            // The received mail ("we will confirm") is not a calendar entry yet; every other kind is.
            boolean calendar = kind != Kind.RECEIVED && kind != Kind.REMINDER && kind != Kind.NO_SHOW;
            String manageUrl = b.getManageToken() == null ? null : frontendUrl.replaceAll("/+$", "") + "/booking/" + b.getManageToken();
            var mail = BookingEmailText.build(kind, biz, facts, reason, calendar, movedFrom, manageUrl, accent(tenantId));

            List<EmailService.Attachment> files = new ArrayList<>();
            if (calendar) {
                String ics = BookingInvite.build(b.getId().toString(), serviceName + (biz.name() == null ? "" : " at " + biz.name()), biz.address(),
                        "Booking " + b.getBookingNumber(), start, end, clock.zone().getId(), kind == Kind.CANCELLED,
                        BookingInvite.sequenceFor(b.getUpdatedAt()), java.time.LocalDateTime.now(ZoneOffset.UTC));
                files.add(new EmailService.Attachment("booking.ics", ics.getBytes(StandardCharsets.UTF_8), "text/calendar"));
            }
            if (pdf != null && kind == Kind.CONFIRMED) {
                files.add(new EmailService.Attachment("booking-confirmation-" + b.getBookingNumber().replaceAll("[^A-Za-z0-9-]", "") + ".pdf", pdf, "application/pdf"));
            }
            var out = new EmailService.Outgoing(b.getClientEmail(), mail.subject(), mail.html(), mail.text(), biz.name(), biz.email(), files, null);
            afterCommit(() -> emailService.sendMessage(out));
        } catch (RuntimeException e) {
            // An email problem must never fail the booking.
            log.warn("[Bookings] Could not prepare the {} email for booking={}: {}", kind, b.getBookingNumber(), e.getMessage());
        }
    }

    /** The business's brand colour from Settings (one of the curated colours), as #RRGGBB. */
    private String accent(TenantId tenantId) {
        try {
            return za.co.handyflow.platform.shared.document.DocumentBranding.of(null, tenantFacade.findBrandColor(tenantId).orElse(null), null, null, false).accent();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The business's name, phone, reply address and address line. A tenant with no details yet still gets a usable (nameless) email. */
    BookingEmailText.Business business(TenantId tenantId) {
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        if (t == null) return new BookingEmailText.Business(null, null, null, null);
        return new BookingEmailText.Business(t.companyName(), t.phone(), t.email(), addressLine(t.address()));
    }

    static String addressLine(java.util.Map<String, String> address) {
        if (address == null || address.isEmpty()) return null;
        Set<String> parts = new LinkedHashSet<>();
        for (String key : List.of("street", "addressLine1", "line1", "addressLine2", "line2", "suburb", "city", "province", "postalCode", "postal_code")) {
            String v = address.get(key);
            if (v != null && !v.isBlank()) parts.add(v.trim());
        }
        if (parts.isEmpty()) address.values().stream().filter(v -> v != null && !v.isBlank()).forEach(v -> parts.add(v.trim()));
        return parts.isEmpty() ? null : String.join(", ", parts);
    }

    /** Written out the way the emails show a time, for the "was" line of a reschedule. */
    public static String was(LocalDate date, java.time.LocalTime start, java.time.LocalTime end) {
        if (date == null || start == null) return null;
        LocalDateTime s = LocalDateTime.of(date, start);
        LocalDateTime e = end == null ? null : (end.equals(java.time.LocalTime.MIDNIGHT) ? date.plusDays(1).atStartOfDay() : LocalDateTime.of(date, end));
        return BookingEmailText.when(s, e);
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
        try { send.run(); } catch (RuntimeException e) { log.warn("[Bookings] Email could not be sent: {}", e.getMessage()); }
    }
}
