package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookings.domain.model.Booking;
import za.co.handyflow.platform.bookings.domain.model.BookingOnlineSettings;
import za.co.handyflow.platform.bookings.domain.model.CustomerMatch;
import za.co.handyflow.platform.bookings.domain.model.OnlineBookingRules;
import za.co.handyflow.platform.bookings.domain.repository.BookingOnlineSettingsRepository;
import za.co.handyflow.platform.bookings.domain.repository.BookingRepository;
import za.co.handyflow.platform.bookings.dto.CreateBookingRequest;
import za.co.handyflow.platform.bookings.dto.OnlineBookingDtos.*;
import za.co.handyflow.platform.bookings.dto.RescheduleBookingRequest;
import za.co.handyflow.platform.bookings.dto.StaffResponse;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.RateLimiter;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSession;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Online booking: the public page's data and actions, and the owner's settings.
 * <p>
 * A business is found by its page address (slug). An unknown address, a switched-off page and a business without the Bookings module all answer
 * the same "not found", so nobody can tell which businesses use HandyFlow. Everything a visitor can do goes through the same scheduling rules
 * as the front desk. A customer later reaches their own booking only through the private key in their link.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingOnlineService {

    private static final HttpStatus UNPROCESSABLE = HttpStatus.UNPROCESSABLE_ENTITY;

    private final BookingOnlineSettingsRepository settingsRepo;
    private final BookingRepository bookingRepo;
    private final BookingsService bookingsService;
    private final TenantFacade tenantFacade;
    private final FeatureGuard featureGuard;
    private final RateLimiter rateLimiter;
    private final BookingClock clock;
    private final za.co.handyflow.platform.crm.CrmFacade crmFacade;

    @Value("${handyflow.frontend-url:https://app.handyflow.co.za}")
    private String frontendUrl = "https://app.handyflow.co.za";

    // ── Owner's settings ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public SettingsResponse settings(TenantId tenantId) {
        BookingOnlineSettings s = settingsRepo.findById(tenantId.getValue()).orElseGet(() -> BookingOnlineSettings.defaults(tenantId.getValue()));
        return toResponse(tenantId, s);
    }

    @Transactional
    public SettingsResponse saveSettings(TenantId tenantId, SettingsRequest req) {
        BookingOnlineSettings s = settingsRepo.findById(tenantId.getValue()).orElseGet(() -> BookingOnlineSettings.defaults(tenantId.getValue()));
        s.update(req.enabled(), req.requireApproval(), req.cancelCutoffHours(),
                OnlineBookingRules.cleanText(req.introText(), 500), OnlineBookingRules.cleanText(req.policyText(), 1000));
        settingsRepo.save(s);
        log.info("[Bookings] Online booking settings saved tenant={} enabled={} approval={}", tenantId, s.isEnabled(), s.isRequireApproval());
        return toResponse(tenantId, s);
    }

    private SettingsResponse toResponse(TenantId tenantId, BookingOnlineSettings s) {
        String slug = tenantFacade.findTenantDetails(tenantId).map(TenantDetails::slug).orElse(null);
        String url = slug == null ? null : frontendUrl.replaceAll("/+$", "") + "/book/" + slug;
        return new SettingsResponse(s.isEnabled(), s.isRequireApproval(), s.getCancelCutoffHours(), s.getIntroText(), s.getPolicyText(), slug, url);
    }

    // ── The public page ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public PublicBusiness business(String slug) {
        Page p = open(slug);
        TenantDetails t = tenantFacade.findTenantDetails(p.tenantId).orElseThrow(() -> notFound());
        List<StaffResponse> staff = bookingsService.getStaff(p.tenantId).stream().filter(StaffResponse::active).toList();
        List<UUID> everyone = staff.stream().map(StaffResponse::id).toList();
        List<PublicService> services = bookingsService.getServices(p.tenantId).stream().filter(s -> OnlineBookingRules.offeredOnline(s.active(), s.bookableOnline())).map(s -> {
            List<UUID> assigned = bookingsService.getServiceStaff(p.tenantId, s.id()).stream().filter(everyone::contains).toList();
            return new PublicService(s.id(), s.name(), s.description(), s.durationMinutes(), s.price(), assigned.isEmpty() ? everyone : assigned);
        }).toList();
        return new PublicBusiness(t.companyName(), t.phone(), t.email(), p.settings.getIntroText(), p.settings.getPolicyText(), p.settings.isRequireApproval(),
                OnlineBookingRules.cutoffText(p.settings.getCancelCutoffHours()), services,
                staff.stream().map(s -> new PublicStaff(s.id(), s.name())).toList());
    }

    @Transactional(readOnly = true)
    public List<PublicSlot> slots(String slug, UUID serviceId, LocalDate date, UUID staffId) {
        Page p = open(slug);
        requireOnlineService(p, serviceId);
        return bookingsService.getAvailableSlots(p.tenantId, serviceId, date, staffId).stream()
                .map(s -> new PublicSlot(s.startTime(), s.endTime(), s.displayLabel())).toList();
    }

    /** A service the owner hid from the public page cannot be reached by guessing its id either. */
    private void requireOnlineService(Page p, UUID serviceId) {
        boolean ok = bookingsService.getServices(p.tenantId).stream()
                .anyMatch(s -> s.id().equals(serviceId) && OnlineBookingRules.offeredOnline(s.active(), s.bookableOnline()));
        if (!ok) throw new HandyFlowException("That service is not available for online booking. Please contact the business.", UNPROCESSABLE, "NOT_ONLINE");
    }

    /** Takes a booking from the public page. Never returns detail about why a slot failed beyond what the customer can act on. */
    public PublicBookResponse book(String slug, PublicBookRequest req) {
        Page p = open(slug);
        if (OnlineBookingRules.isBot(req.website())) {
            // Pretend it worked so a script learns nothing, but create nothing.
            return new PublicBookResponse("PENDING", "PENDING", null, "Thank you. We have your request.");
        }
        requireOnlineService(p, req.serviceId());
        String email = OnlineBookingRules.cleanEmail(req.email());
        String problem = OnlineBookingRules.problem(req.name(), email, req.phone(), req.consent());
        if (problem != null) throw new HandyFlowException(problem, UNPROCESSABLE, "INVALID_DETAILS");
        // Slow down floods: a few per person, and a ceiling per business so one flood cannot fill a diary.
        if (!rateLimiter.tryConsume("bookings:online:email:" + p.tenantId.getValue() + ":" + email, 5, 60 * 60 * 1_000L)
                || !rateLimiter.tryConsume("bookings:online:tenant:" + p.tenantId.getValue(), 200, 60 * 60 * 1_000L)) {
            throw new HandyFlowException("Too many bookings were made just now. Please try again later or contact the business.", HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_BOOKINGS");
        }

        // Link to the customer record when exactly one has this email; refuse a blocked customer without saying why.
        var match = CustomerMatch.decide(crmFacade.findCustomersByEmail(p.tenantId, email).stream()
                .map(c -> new CustomerMatch.Candidate(c.id(), c.isBlocked())).toList());
        if (match.kind() == CustomerMatch.Kind.BLOCKED) throw new HandyFlowException(CustomerMatch.REFUSAL, UNPROCESSABLE, "NOT_ONLINE");

        String token = OnlineBookingRules.newToken();
        boolean autoConfirm = !p.settings.isRequireApproval();
        CreateBookingRequest create = new CreateBookingRequest(req.serviceId(), req.staffId(), null, OnlineBookingRules.cleanText(req.name(), 200), email,
                OnlineBookingRules.cleanText(req.phone(), 30), req.date(), req.startTime(), OnlineBookingRules.cleanText(req.notes(), 1000));
        Booking b;
        String previous = TenantContext.getTenantId();
        try {
            TenantContext.setTenantId(p.tenantId.getValue().toString());
            b = bookingsService.createOnline(p.tenantId, create, autoConfirm, token, match.customerId());
        } finally {
            if (previous == null) TenantContext.clear(); else TenantContext.setTenantId(previous);
        }
        String msg = autoConfirm ? "You are booked. We have emailed you the details." : "Thank you. We have your request and will confirm it by email.";
        return new PublicBookResponse(b.getBookingNumber(), b.getStatus(), token, msg);
    }

    // ── The customer's own booking ────────────────────────────────────────────

    @Transactional(readOnly = true)
    public ManageResponse manage(String token) {
        Booking b = byToken(token);
        return describe(b);
    }

    public ManageResponse cancel(String token, String reason) {
        Booking b = byToken(token);
        TenantId tenantId = TenantId.of(b.getTenantId());
        BookingOnlineSettings s = settingsFor(tenantId);
        if (!OnlineBookingRules.canCancel(b.getStatus(), LocalDateTime.of(b.getBookingDate(), b.getStartTime()), clock.now(), s.getCancelCutoffHours())) {
            throw new HandyFlowException("This booking can no longer be cancelled online. " + OnlineBookingRules.cutoffText(s.getCancelCutoffHours()), HttpStatus.CONFLICT, "CANNOT_CANCEL");
        }
        String note = OnlineBookingRules.cleanText(reason, 300);
        String previous = TenantContext.getTenantId();
        try {
            TenantContext.setTenantId(tenantId.getValue().toString());
            bookingsService.cancelBooking(tenantId, b.getId(), note == null ? "Cancelled by the customer" : "Cancelled by the customer: " + note);
        } finally {
            if (previous == null) TenantContext.clear(); else TenantContext.setTenantId(previous);
        }
        return describe(byToken(token));
    }

    /** Free times for the customer's own booking: the same service and the same person, on the day they pick. */
    @Transactional(readOnly = true)
    public List<PublicSlot> manageSlots(String token, LocalDate date) {
        Booking b = byToken(token);
        if (!rateLimiter.tryConsume("bookings:online:manage-slots:" + token, 120, 60 * 60 * 1_000L)) throw tooMany();
        requireChangeable(b);
        return bookingsService.getAvailableSlots(TenantId.of(b.getTenantId()), b.getServiceId(), date, b.getStaffId()).stream()
                .map(s -> new PublicSlot(s.startTime(), s.endTime(), s.displayLabel())).toList();
    }

    /** The customer moves their own booking. Same rules as any booking (hours, blocks, other bookings, rooms, lead time) and the same cut-off as cancelling. */
    public ManageResponse move(String token, LocalDate date, java.time.LocalTime startTime) {
        Booking b = byToken(token);
        if (!rateLimiter.tryConsume("bookings:online:manage-move:" + token, 5, 60 * 60 * 1_000L)) throw tooMany();
        requireChangeable(b);
        if (date.equals(b.getBookingDate()) && startTime.equals(b.getStartTime()))
            throw new HandyFlowException("That is the time you already have.", HttpStatus.CONFLICT, "SAME_TIME");
        TenantId tenantId = TenantId.of(b.getTenantId());
        String previous = TenantContext.getTenantId();
        try {
            TenantContext.setTenantId(tenantId.getValue().toString());
            bookingsService.rescheduleBooking(tenantId, b.getId(), new RescheduleBookingRequest(date, startTime, "Moved by the customer"));
        } finally {
            if (previous == null) TenantContext.clear(); else TenantContext.setTenantId(previous);
        }
        return describe(byToken(token));
    }

    private void requireChangeable(Booking b) {
        BookingOnlineSettings s = settingsFor(TenantId.of(b.getTenantId()));
        if (!OnlineBookingRules.canCancel(b.getStatus(), LocalDateTime.of(b.getBookingDate(), b.getStartTime()), clock.now(), s.getCancelCutoffHours())) {
            throw new HandyFlowException("This booking can no longer be changed online. " + OnlineBookingRules.cutoffText(s.getCancelCutoffHours()), HttpStatus.CONFLICT, "CANNOT_CHANGE");
        }
    }

    private static HandyFlowException tooMany() {
        return new HandyFlowException("Too many attempts. Please try again later or contact the business.", HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS");
    }

    private ManageResponse describe(Booking b) {
        TenantId tenantId = TenantId.of(b.getTenantId());
        BookingOnlineSettings s = settingsFor(tenantId);
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        var detail = bookingsService.getBooking(tenantId, b.getId());
        boolean can = OnlineBookingRules.canCancel(b.getStatus(), LocalDateTime.of(b.getBookingDate(), b.getStartTime()), clock.now(), s.getCancelCutoffHours());
        return new ManageResponse(t == null ? null : t.companyName(), b.getBookingNumber(), b.getStatus(), detail.serviceName(), detail.staffName(),
                b.getBookingDate(), b.getStartTime(), b.getEndTime(), b.getPrice(), can, OnlineBookingRules.cutoffText(s.getCancelCutoffHours()),
                s.getPolicyText(), t == null ? null : t.phone(), t == null ? null : t.email(), can);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private record Page(TenantId tenantId, BookingOnlineSettings settings) {}

    private Page open(String slug) {
        TenantId tenantId = tenantFacade.findTenantIdBySlug(slug).orElseThrow(BookingOnlineService::notFound);
        BookingOnlineSettings s = settingsRepo.findById(tenantId.getValue()).filter(BookingOnlineSettings::isEnabled).orElseThrow(BookingOnlineService::notFound);
        if (!featureGuard.hasModuleFor(tenantId, "bookings")) throw notFound();
        return new Page(tenantId, s);
    }

    private BookingOnlineSettings settingsFor(TenantId tenantId) {
        return settingsRepo.findById(tenantId.getValue()).orElseGet(() -> BookingOnlineSettings.defaults(tenantId.getValue()));
    }

    private Booking byToken(String token) {
        if (!OnlineBookingRules.looksLikeToken(token)) throw notFound();
        return TenantSession.enter(bookingRepo.findByManageToken(token).orElseThrow(BookingOnlineService::notFound), Booking::getTenantId);
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Page", "online-booking");
    }
}
