package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyBooking;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyInvoice;
import za.co.handyflow.platform.bookingagency.domain.model.NudgeRules;
import za.co.handyflow.platform.bookingagency.domain.model.ReminderRules;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyBookingRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyInvoiceRepository;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sends reminders. Bookings: every hour, a reminder to the customer in the last 24 hours before the booking. Invoices: every weekday morning,
 * a reminder to the client about invoices still unpaid after their due date. Only for agencies that still have the module. Safe to run twice:
 * each reminder is taken by one UPDATE that only one run can win (see BookingAgencyReminderService). One bad row never stops the rest.
 * Switch off with {@code bookingagency.reminders.enabled=false}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingAgencyReminderJob {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final BookAgencyBookingRepository bookingRepo;
    private final BookAgencyInvoiceRepository invoiceRepo;
    private final BookingAgencyReminderService reminders;
    private final BookingAgencyMessageService messages;
    private final FeatureGuard featureGuard;

    @Value("${bookingagency.reminders.enabled:true}")
    private boolean enabled = true;

    @Scheduled(cron = "0 5 * * * *", zone = "Africa/Johannesburg")
    public void bookingSweep() {
        SchedulerLease.run(lease, "bookingagency.BookingAgencyReminderJob.bookingSweep", Duration.ofMinutes(10), this::bookingSweepNow);
    }

    void bookingSweepNow() {
        if (!enabled) return;
        int n = sendBookingReminders(Instant.now());
        if (n > 0) log.info("Booking agency: {} booking reminder(s) sent", n);
    }

    @Scheduled(cron = "0 15 9 * * *", zone = "Africa/Johannesburg")
    public void approvalSweep() {
        SchedulerLease.run(lease, "bookingagency.BookingAgencyReminderJob.approvalSweep", Duration.ofMinutes(60), this::approvalSweepNow);
    }

    void approvalSweepNow() {
        if (!enabled) return;
        int n = sendApprovalNudges(Instant.now());
        if (n > 0) log.info("Booking agency: {} approval nudge(s) sent", n);
    }

    @Scheduled(cron = "0 20 * * * *", zone = "Africa/Johannesburg")
    public void messageSweep() {
        SchedulerLease.run(lease, "bookingagency.BookingAgencyReminderJob.messageSweep", Duration.ofMinutes(10), this::messageSweepNow);
    }

    void messageSweepNow() {
        if (!enabled) return;
        int n = sendMessageNudges(Instant.now());
        if (n > 0) log.info("Booking agency: {} unread-message nudge(s) sent", n);
    }

    @Scheduled(cron = "0 30 8 * * MON-FRI", zone = "Africa/Johannesburg")
    public void invoiceSweep() {
        SchedulerLease.run(lease, "bookingagency.BookingAgencyReminderJob.invoiceSweep", Duration.ofMinutes(60), this::invoiceSweepNow);
    }

    void invoiceSweepNow() {
        if (!enabled) return;
        Instant now = Instant.now();
        int n = sendInvoiceReminders(LocalDate.now(ReminderRules.SA), now);
        if (n > 0) log.info("Booking agency: {} invoice reminder(s) sent", n);
    }

    /** Public so a test or an admin tool can run it for a chosen moment. Returns how many reminders went out. */
    public int sendBookingReminders(Instant now) {
        // A client's clock can be up to 14 hours from South Africa's, so look wide and let ReminderRules decide for each booking.
        LocalDateTime sa = LocalDateTime.ofInstant(now, ReminderRules.SA);
        int sent = 0;
        Map<UUID, Boolean> moduleOn = new HashMap<>();
        for (BookAgencyBooking b : bookingRepo.findReminderCandidates(sa.minusHours(14), sa.plusHours(ReminderRules.BOOKING_WINDOW_HOURS + 14))) {
            try {
                if (!moduleOn.computeIfAbsent(b.getTenantId(), t -> featureGuard.hasModuleFor(TenantId.of(t), "bookingagency"))) continue;
                if (reminders.remindBooking(b.getId(), now)) sent++;
            } catch (RuntimeException e) {
                log.error("Booking reminder failed for booking {}: {}", b.getBookingNumber(), e.getMessage(), e);
            }
        }
        return sent;
    }

    public int sendApprovalNudges(Instant now) {
        LocalDateTime sa = LocalDateTime.ofInstant(now, ReminderRules.SA);
        int sent = 0;
        Map<UUID, Boolean> moduleOn = new HashMap<>();
        for (BookAgencyBooking b : bookingRepo.findNudgeCandidates(sa.minusHours(14), NudgeRules.MAX_NUDGES)) {
            try {
                if (!moduleOn.computeIfAbsent(b.getTenantId(), t -> featureGuard.hasModuleFor(TenantId.of(t), "bookingagency"))) continue;
                if (reminders.nudgeApproval(b.getId(), now)) sent++;
            } catch (RuntimeException e) {
                log.error("Approval nudge failed for booking {}: {}", b.getBookingNumber(), e.getMessage(), e);
            }
        }
        return sent;
    }

    /** Nudges the client's contact about messages still unread. Only for agencies that still have the module. */
    public int sendMessageNudges(Instant now) {
        int sent = 0;
        for (UUID id : messages.nudgeCandidates()) {
            try {
                if (messages.nudge(id, now)) sent++;
            } catch (RuntimeException e) {
                log.error("Message nudge failed for message {}: {}", id, e.getMessage(), e);
            }
        }
        return sent;
    }

    public int sendInvoiceReminders(LocalDate today, Instant now) {
        if (today.getDayOfWeek() == DayOfWeek.SATURDAY || today.getDayOfWeek() == DayOfWeek.SUNDAY) return 0;
        int sent = 0;
        Map<UUID, Boolean> moduleOn = new HashMap<>();
        for (BookAgencyInvoice inv : invoiceRepo.findReminderCandidates(today, ReminderRules.INVOICE_MAX_REMINDERS)) {
            try {
                if (!moduleOn.computeIfAbsent(inv.getTenantId(), t -> featureGuard.hasModuleFor(TenantId.of(t), "bookingagency"))) continue;
                if (reminders.remindInvoice(inv.getId(), today, now)) sent++;
            } catch (RuntimeException e) {
                log.error("Invoice reminder failed for invoice {}: {}", inv.getInvoiceNumber(), e.getMessage(), e);
            }
        }
        return sent;
    }
}
