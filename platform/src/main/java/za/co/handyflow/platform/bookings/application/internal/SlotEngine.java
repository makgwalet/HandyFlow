package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.bookings.domain.model.Booking;
import za.co.handyflow.platform.bookings.domain.model.BookingAvailability;
import za.co.handyflow.platform.bookings.domain.model.BookingBlock;
import za.co.handyflow.platform.bookings.domain.model.SchedulingRules;
import za.co.handyflow.platform.bookings.domain.model.SchedulingRules.Span;
import za.co.handyflow.platform.bookings.domain.repository.BookingAvailabilityRepository;
import za.co.handyflow.platform.bookings.domain.repository.BookingBlockRepository;
import za.co.handyflow.platform.bookings.domain.repository.BookingRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Loads one person's day (working hours, blocks, other bookings) and hands it to {@link SchedulingRules}. The same rules answer
 * "which times are free" and "can this booking go here", so the list and the save can never disagree.
 * A {@code null} resource is the business as a whole (a business with no staff records).
 */
@Component
@RequiredArgsConstructor
public class SlotEngine {

    private final BookingAvailabilityRepository availabilityRepo;
    private final BookingBlockRepository        blockRepo;
    private final BookingRepository             bookingRepo;

    /** The grid free times are offered on. */
    public static final int STEP_MINUTES = 30;

    /** What the engine needs to know about a service. */
    public record Svc(int duration, int bufferBefore, int bufferAfter, int leadMinutes, int maxAdvanceDays) {}

    /** One person's day. */
    public record Day(List<Span> shifts, List<Span> blocks, List<Span> busy) {}

    public Day dayFor(TenantId tenantId, UUID resourceId, LocalDate date, UUID ignoreBookingId) {
        int dow = SchedulingRules.dayOfWeek(date);
        List<Span> own = resourceId == null ? List.of() : spans(availabilityRepo.findStaffOnly(tenantId, resourceId), dow);
        List<Span> business = spans(availabilityRepo.findTenantWide(tenantId), dow);
        List<Span> shifts = SchedulingRules.shiftsFor(own, business);

        List<Span> blocks = new ArrayList<>();
        for (BookingBlock b : blockRepo.findForStaffOnDate(tenantId, resourceId, date)) {
            if (b.isFullDay()) blocks.add(SchedulingRules.FULL_DAY);
            else if (b.getEndTime() == null) blocks.add(new Span(SchedulingRules.minutes(b.getStartTime()), SchedulingRules.DAY));
            else blocks.add(new Span(SchedulingRules.minutes(b.getStartTime()), SchedulingRules.endMinutes(b.getStartTime(), b.getEndTime())));
        }

        List<Booking> bookings = resourceId == null ? bookingRepo.findActiveOnDateNoStaff(tenantId, date) : bookingRepo.findActiveOnDate(resourceId, date);
        List<Span> busy = new ArrayList<>();
        for (Booking b : bookings) {
            if (ignoreBookingId != null && ignoreBookingId.equals(b.getId())) continue;
            busy.add(SchedulingRules.occupied(SchedulingRules.minutes(b.getStartTime()), b.getDurationMinutes(), b.getBufferBeforeMinutes(), b.getBufferAfterMinutes()));
        }
        return new Day(shifts, blocks, busy);
    }

    /** Start times (minutes since midnight) that can be booked for this service on this day. */
    public List<Integer> freeStarts(TenantId tenantId, UUID resourceId, LocalDate date, Svc svc, LocalDateTime now) {
        Day d = dayFor(tenantId, resourceId, date, null);
        return SchedulingRules.freeStarts(date, svc.duration(), svc.bufferBefore(), svc.bufferAfter(), d.shifts(), d.blocks(), d.busy(),
                now, svc.leadMinutes(), svc.maxAdvanceDays(), STEP_MINUTES);
    }

    /** Why this exact start cannot be booked, or null. {@code ignoreBookingId} is the booking being moved, if any. */
    public String problem(TenantId tenantId, UUID resourceId, LocalDate date, int startMinutes, Svc svc, LocalDateTime now, UUID ignoreBookingId) {
        Day d = dayFor(tenantId, resourceId, date, ignoreBookingId);
        return SchedulingRules.problem(date, startMinutes, svc.duration(), svc.bufferBefore(), svc.bufferAfter(), d.shifts(), d.blocks(), d.busy(),
                now, svc.leadMinutes(), svc.maxAdvanceDays());
    }

    private static List<Span> spans(List<BookingAvailability> rows, int dow) {
        List<Span> out = new ArrayList<>();
        for (BookingAvailability a : rows) {
            if (a.getDayOfWeek() != dow || a.getStartTime() == null || a.getEndTime() == null) continue;
            int s = SchedulingRules.minutes(a.getStartTime());
            int e = SchedulingRules.endMinutes(a.getStartTime(), a.getEndTime());
            if (e > s) out.add(new Span(s, e));
        }
        return out;
    }
}
