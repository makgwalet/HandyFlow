package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookings.domain.model.Booking;
import za.co.handyflow.platform.bookings.domain.repository.BookingRepository;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends the customer reminders: every hour, a reminder to each customer whose appointment (waiting or confirmed) starts within the next
 * 24 hours and who has not been reminded. Only for businesses that still have the Bookings module. Only one server runs a sweep at a time
 * (the lease), and each reminder is claimed by one UPDATE, so nothing is sent twice even if two sweeps overlap. One bad row never stops the rest.
 * Switch off with {@code bookings.reminders.enabled=false}.
 *
 * (Earlier this ran once at 20:00 for "tomorrow" and only for confirmed bookings: a booking made after 20:00 was never reminded, and a
 * waiting booking never was.)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingReminderScheduler {

    private final BookingRepository bookingRepo;
    private final BookingClock clock;
    private final BookingReminderService reminders;
    private final FeatureGuard featureGuard;
    private final SchedulerLease lease;

    @Value("${bookings.reminders.enabled:true}")
    private boolean enabled = true;

    @Scheduled(cron = "0 10 * * * *")
    public void sweep() {
        if (!enabled) return;
        lease.runExclusively("bookings-reminders", Duration.ofMinutes(20), () -> {
            int n = sendReminders(Instant.now());
            if (n > 0) log.info("[Bookings] {} reminder(s) sent", n);
        });
    }

    /** Public so a test or an admin tool can run it for a chosen moment. Returns how many reminders went out. */
    public int sendReminders(Instant now) {
        LocalDate today = java.time.LocalDateTime.ofInstant(now, clock.zone()).toLocalDate();
        AtomicInteger sent = new AtomicInteger();
        Map<UUID, Boolean> moduleOn = new HashMap<>();
        // Today and tomorrow cover the next 24 hours; the day before is kept so an appointment just after midnight is never missed.
        for (Booking b : bookingRepo.findReminderCandidates(today.minusDays(1), today.plusDays(2))) {
            try {
                if (!moduleOn.computeIfAbsent(b.getTenantId(), t -> featureGuard.hasModuleFor(TenantId.of(t), "bookings"))) continue;
                if (reminders.remind(b.getId(), now)) sent.incrementAndGet();
            } catch (RuntimeException e) {
                log.error("[Bookings] Reminder failed for booking {}: {}", b.getBookingNumber(), e.getMessage(), e);
            }
        }
        return sent.get();
    }
}
