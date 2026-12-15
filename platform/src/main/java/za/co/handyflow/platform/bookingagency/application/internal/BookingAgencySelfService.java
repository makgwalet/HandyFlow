package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyBooking;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyClient;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyOffering;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyResource;
import za.co.handyflow.platform.bookingagency.domain.model.SelfServiceRules;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyBookingRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyClientRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyOfferingRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyResourceRepository;
import za.co.handyflow.platform.bookingagency.dto.ScheduleDtos.AvailabilityResponse;
import za.co.handyflow.platform.bookingagency.dto.SelfServiceDtos.ManageResponse;
import za.co.handyflow.platform.bookingagency.dto.SelfServiceDtos.Slot;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.RateLimiter;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * A customer moving or cancelling their own booking from the private link in their email (BA-25).
 * <p>
 * The key in the link is the whole proof, so everything that is wrong with it (a malformed key, an unknown key, a client that has switched
 * the link off, a client or module that is gone) answers the same "not found". Every change goes through the same scheduling rules as the
 * front desk ({@link BookingAgencyService#rescheduleBooking}), the same cut-off applies to moving and cancelling, and the client's contact
 * is told by email. This class is deliberately not transactional: each change runs in the transaction of the service it calls, and the
 * emails go out after those commit.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingAgencySelfService {

    private final BookAgencyBookingRepository bookingRepo;
    private final BookAgencyClientRepository clientRepo;
    private final BookAgencyOfferingRepository offeringRepo;
    private final BookAgencyResourceRepository resourceRepo;
    private final BookingAgencyService agencyService;
    private final BookingAgencyScheduleService schedule;
    private final AgencyDocumentService documents;
    private final AgencyMailer mailer;
    private final AccessLogService accessLog;
    private final FeatureGuard featureGuard;
    private final RateLimiter rateLimiter;

    /** Hours before the start after which the customer can no longer change a booking themselves. */
    @Value("${bookingagency.self-service.cutoff-hours:24}")
    private int cutoffHours = SelfServiceRules.DEFAULT_CUTOFF_HOURS;

    private static final long HOUR_MS = 60 * 60 * 1_000L;

    private record Found(BookAgencyBooking booking, BookAgencyClient client, TenantId tenantId) {}

    @Transactional(readOnly = true)
    public ManageResponse manage(String token) {
        return describe(find(token));
    }

    public ManageResponse cancel(String token, String reason) {
        Found f = find(token);
        if (!rateLimiter.tryConsume("bookingagency:self:cancel:" + token, 10, HOUR_MS)) throw tooMany();
        requireChangeable(f, "cancelled");
        String note = SelfServiceRules.cleanText(reason, 300);
        String offering = offeringName(f.booking());
        runAs(f.tenantId(), () -> agencyService.cancelBooking(f.tenantId(), f.booking().getId(), SelfServiceRules.cancelReason(reason), null));
        BookAgencyBooking after = bookingRepo.findByManageToken(token).orElse(f.booking());
        mailer.customerChanged(f.client(), after, offering, documents.identity(f.tenantId()), true, null, note);
        accessLog.didAs(f.tenantId(), f.client().getId(), null, "Customer (email link)", AccessLogService.CUSTOMER_CANCELLED, f.booking().getBookingNumber());
        return describe(new Found(after, f.client(), f.tenantId()));
    }

    /** Free times for the customer's own booking: the same service and the same person, on the day they pick, not counting their own slot as busy. */
    @Transactional(readOnly = true)
    public List<Slot> slots(String token, LocalDate date) {
        Found f = find(token);
        if (!rateLimiter.tryConsume("bookingagency:self:slots:" + token, 120, HOUR_MS)) throw tooMany();
        requireChangeable(f, "changed");
        return freeStarts(f, date);
    }

    /** The customer moves their own booking. Same rules as any booking, and the time must be one that was offered. */
    public ManageResponse move(String token, LocalDate date, LocalTime startTime) {
        Found f = find(token);
        if (!rateLimiter.tryConsume("bookingagency:self:move:" + token, 5, HOUR_MS)) throw tooMany();
        requireChangeable(f, "changed");
        BookAgencyBooking b = f.booking();
        LocalDateTime target = LocalDateTime.of(date, startTime);
        if (target.equals(b.getStartDatetime()))
            throw new HandyFlowException("That is the time you already have.", HttpStatus.CONFLICT, "SAME_TIME");
        if (freeStarts(f, date).stream().noneMatch(s -> s.startTime().equals(startTime)))
            throw new HandyFlowException("That time is no longer available. Please choose another.", HttpStatus.CONFLICT, "SLOT_TAKEN");
        LocalDateTime was = b.getStartDatetime();
        boolean waiting = "PENDING".equals(b.getStatus());
        String offering = offeringName(b);
        runAs(f.tenantId(), () -> agencyService.rescheduleBooking(f.tenantId(), b.getId(), target, null, null));
        BookAgencyBooking after = bookingRepo.findByManageToken(token).orElse(b);
        // A waiting booking sends the client an approval request of its own, so a second email would only repeat it.
        if (!waiting) mailer.customerChanged(f.client(), after, offering, documents.identity(f.tenantId()), false, was, null);
        accessLog.didAs(f.tenantId(), f.client().getId(), null, "Customer (email link)", AccessLogService.CUSTOMER_MOVED, b.getBookingNumber() + " from " + was + " to " + target);
        return describe(new Found(after, f.client(), f.tenantId()));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Found find(String token) {
        if (!SelfServiceRules.looksLikeToken(token)) throw notFound();
        BookAgencyBooking b = bookingRepo.findByManageToken(token).orElseThrow(BookingAgencySelfService::notFound);
        TenantId tenantId = TenantId.of(b.getTenantId());
        if (!featureGuard.hasModuleFor(tenantId, "bookingagency")) throw notFound();
        BookAgencyClient client = clientRepo.findActiveById(b.getTenantId(), b.getClientId()).orElseThrow(BookingAgencySelfService::notFound);
        if (!client.isCustomerSelfService()) throw notFound();
        return new Found(b, client, tenantId);
    }

    private boolean can(Found f) {
        return SelfServiceRules.canChange(f.booking().getStatus(), f.booking().getStartDatetime(), schedule.clientNow(f.client()), cutoff());
    }

    private int cutoff() { return SelfServiceRules.cutoff(cutoffHours); }

    private void requireChangeable(Found f, String what) {
        if (!can(f)) {
            throw new HandyFlowException("This booking can no longer be " + what + " online. " + SelfServiceRules.cutoffText(cutoff()), HttpStatus.CONFLICT, "CANNOT_CHANGE");
        }
    }

    private List<Slot> freeStarts(Found f, LocalDate date) {
        BookAgencyBooking b = f.booking();
        AvailabilityResponse a = schedule.availability(f.tenantId(), b.getClientId(), b.getOfferingId(), date, b.getResourceId(), b.getId());
        int minutes = a.durationMinutes();
        return a.resources().stream().flatMap(r -> r.starts().stream())
                .map(t -> new Slot(t, t.plusMinutes(minutes), String.format("%02d:%02d", t.getHour(), t.getMinute()))).toList();
    }

    private ManageResponse describe(Found f) {
        BookAgencyBooking b = f.booking();
        BookAgencyClient c = f.client();
        String resource = b.getResourceId() == null ? null : resourceRepo.findById(b.getResourceId()).map(BookAgencyResource::getName).orElse(null);
        boolean can = can(f);
        String note = SelfServiceRules.cutoffText(cutoff());
        if (can && "PENDING".equals(b.getStatus())) note += " This booking is waiting for " + c.getTradingName() + " to confirm it.";
        return new ManageResponse(c.getTradingName(), b.getBookingNumber(), b.getStatus(), offeringName(b), resource,
                b.getStartDatetime().toLocalDate(), b.getStartDatetime().toLocalTime(), b.getEndDatetime().toLocalTime(), null,
                can, note, null, c.getContactPhone(), c.getContactEmail(), can);
    }

    private String offeringName(BookAgencyBooking b) {
        return offeringRepo.findById(b.getOfferingId()).map(BookAgencyOffering::getName).orElse("Your appointment");
    }

    /** Runs a change with the business set, the way the public booking page does, and puts back whatever was set before. */
    private static void runAs(TenantId tenantId, Runnable change) {
        String previous = TenantContext.getTenantId();
        try {
            TenantContext.setTenantId(tenantId.getValue().toString());
            change.run();
        } finally {
            if (previous == null) TenantContext.clear(); else TenantContext.setTenantId(previous);
        }
    }

    private static HandyFlowException tooMany() {
        return new HandyFlowException("Too many attempts. Please try again later or contact the business.", HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS");
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Page", "agency-booking");
    }
}
