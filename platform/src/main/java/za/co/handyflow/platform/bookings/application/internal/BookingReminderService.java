package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookings.domain.model.Booking;
import za.co.handyflow.platform.bookings.domain.model.BookingEmailText;
import za.co.handyflow.platform.bookings.domain.model.BookingReminderRules;
import za.co.handyflow.platform.bookings.domain.model.BookingService;
import za.co.handyflow.platform.bookings.domain.model.BookingStaff;
import za.co.handyflow.platform.bookings.domain.repository.BookingRepository;
import za.co.handyflow.platform.bookings.domain.repository.BookingServiceRepository;
import za.co.handyflow.platform.bookings.domain.repository.BookingStaffRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Sends one reminder at a time, each in its own transaction (called from another bean, so the transaction really applies). The reminder is
 * taken first with a single UPDATE that only one caller can win, so two servers or a rerun can never send the same one twice. If the email then
 * fails it is logged and not retried: a missed reminder is better than a repeated one.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingReminderService {

    private final BookingRepository bookingRepo;
    private final BookingServiceRepository serviceRepo;
    private final BookingStaffRepository staffRepo;
    private final BookingMailer mailer;
    private final BookingClock clock;

    /** Returns true when a reminder was taken and handed to the mailer. */
    @Transactional
    public boolean remind(UUID bookingId, Instant now) {
        Booking b = bookingRepo.findById(bookingId).orElse(null);
        if (b == null) return false;
        LocalDateTime nowLocal = LocalDateTime.ofInstant(now, clock.zone());
        LocalDateTime start = LocalDateTime.of(b.getBookingDate(), b.getStartTime());
        if (!BookingReminderRules.due(b.getStatus(), b.getClientEmail(), b.isReminderSent(), start, nowLocal, b.getCreatedAt(), now)) return false;
        if (bookingRepo.claimReminder(bookingId, now) == 0) return false;
        TenantId tenant = TenantId.of(b.getTenantId());
        String service = serviceRepo.findById(b.getServiceId()).map(BookingService::getName).orElse("Appointment");
        String staff = b.getStaffId() == null ? null : staffRepo.findByTenantAndId(tenant, b.getStaffId()).map(BookingStaff::getName).orElse(null);
        mailer.send(tenant, b, BookingEmailText.Kind.REMINDER, service, staff, null, null, null);
        return true;
    }
}
