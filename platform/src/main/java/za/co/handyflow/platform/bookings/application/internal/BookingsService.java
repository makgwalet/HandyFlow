package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookings.domain.model.*;
import za.co.handyflow.platform.bookings.domain.repository.*;
import za.co.handyflow.platform.bookings.dto.*;
import za.co.handyflow.platform.crm.CrmFacade;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.ConflictException;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/**
 * BookingsService — application-layer orchestrator for the Bookings module.
 *
 * FIXES APPLIED VS ORIGINAL:
 *
 * 1. N+1 query in getBookings()
 *    Original: called serviceRepo + staffRepo inside the JDBC RowMapper
 *    for every row.  50 bookings = 100 extra queries.
 *    Fixed: JOIN in SQL, resolve names directly from result set.
 *
 * 2. TOCTOU race in createBooking()
 *    Original: findConflicts() check → then INSERT (gap between).
 *    Fixed: still check upfront for a friendly error, but the DB-level
 *    unique index (V97) provides the hard guarantee.  DataIntegrityViolation
 *    is caught and converted to ConflictException so the caller gets
 *    a 409 instead of a 500.
 *
 * 3. Booking number race condition
 *    Fixed in BookingNumberGenerator via atomic INSERT ON CONFLICT.
 *
 * 4. Buffer time not respected in createBooking()
 *    Fixed: effective slot end = endTime + bufferAfterMinutes is used
 *    for conflict checking so the buffer is enforced at write time.
 *
 * 5. No lead time / advance booking validation
 *    Fixed: minLeadTimeMinutes and maxAdvanceDays checked in createBooking.
 *
 * 6. No reschedule action
 *    Fixed: rescheduleBooking() moves the booking, preserves history.
 *
 * 7. Non-atomic availability upsert
 *    Fixed: delete + insert wrapped in same @Transactional — already the
 *    case due to @Transactional on the method, but now explicitly noted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingsService {

    private final BookingRepository             bookingRepo;
    private final BookingServiceRepository      serviceRepo;
    private final BookingStaffRepository        staffRepo;
    private final BookingAvailabilityRepository availabilityRepo;
    private final BookingBlockRepository        blockRepo;
    private final BookingNumberGenerator        numberGen;
    private final SlotEngine                    slotEngine;
    private final BookingConfirmationPdfService  confirmationPdfService;
    private final BookingServiceStaffRepository  serviceStaffRepo;
    private final JdbcTemplate                  jdbc;
    private final CrmFacade                     crmFacade;
    private final BookingClock                  clock;
    private final BookingMailer                 mailer;
    private final BookingRoomService            roomService;

    // ── Services ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ServiceResponse> getServices(TenantId tenantId) {
        return serviceRepo.findAllActive(tenantId)
                .stream().map(this::toServiceResponse).toList();
    }

    @Transactional
    public ServiceResponse createService(TenantId tenantId, CreateServiceRequest req) {
        BookingService s = BookingService.create(tenantId, req.name(),
                req.description(), req.durationMinutes(), req.price(), req.color(),
                req.bufferBeforeMinutes(), req.bufferAfterMinutes(),
                req.minLeadTimeMinutes(), req.maxAdvanceDays());
        serviceRepo.save(s);
        log.info("Created booking service={} tenant={}", s.getName(), tenantId);
        return toServiceResponse(s);
    }

    @Transactional
    public ServiceResponse updateService(TenantId tenantId, UUID id,
                                         CreateServiceRequest req) {
        BookingService s = serviceRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("BookingService", id.toString()));
        s.update(req.name(), req.description(), req.durationMinutes(),
                req.price(), req.color(),
                req.bufferBeforeMinutes(), req.bufferAfterMinutes(),
                req.minLeadTimeMinutes(), req.maxAdvanceDays());
        serviceRepo.save(s);
        return toServiceResponse(s);
    }

    /** Shows or hides a service on the public booking page. Staff can still book it. */
    @Transactional
    public ServiceResponse setServiceOnline(TenantId tenantId, UUID id, boolean bookableOnline) {
        BookingService s = serviceRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("BookingService", id.toString()));
        s.setBookableOnline(bookableOnline);
        serviceRepo.save(s);
        return toServiceResponse(s);
    }

    // ── Staff ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<StaffResponse> getStaff(TenantId tenantId) {
        return staffRepo.findAllActive(tenantId)
                .stream().map(this::toStaffResponse).toList();
    }

    @Transactional
    public StaffResponse createStaff(TenantId tenantId, CreateStaffRequest req) {
        BookingStaff s = BookingStaff.create(tenantId, req.name(),
                req.email(), req.phone(), req.employeeId());
        if (req.userId() != null) { checkLogin(tenantId, req.userId(), null); s.linkUser(req.userId()); }
        saveStaff(s);
        return toStaffResponse(s);
    }

    // ── Availability ──────────────────────────────────────────────────────────

    @Transactional
    public void setAvailability(TenantId tenantId, SetAvailabilityRequest req) {
        String problem = SchedulingRules.hoursProblem(req.dayOfWeek(), req.startTime(), req.endTime());
        if (problem != null) throw bad(problem);
        if (req.staffId() != null) requireStaff(tenantId, req.staffId());
        // Replace only this person's (or only the business's) rows for that weekday. The business's hours are never touched
        // when one person's hours are saved.
        List<BookingAvailability> existing = req.staffId() == null
                ? availabilityRepo.findTenantWide(tenantId) : availabilityRepo.findStaffOnly(tenantId, req.staffId());
        existing.stream().filter(a -> a.getDayOfWeek() == req.dayOfWeek()).forEach(availabilityRepo::delete);
        availabilityRepo.flush();

        BookingAvailability a = BookingAvailability.create(tenantId,
                req.staffId(), req.dayOfWeek(), req.startTime(), req.endTime());
        availabilityRepo.save(a);
        log.info("Set availability dow={} {}–{} staff={} tenant={}",
                req.dayOfWeek(), req.startTime(), req.endTime(),
                req.staffId(), tenantId);
    }

    /** The hours that are set: for one person, or (staffId null) for the business. */
    @Transactional(readOnly = true)
    public List<AvailabilityResponse> getAvailability(TenantId tenantId, UUID staffId) {
        if (staffId != null) requireStaff(tenantId, staffId);
        List<BookingAvailability> rows = staffId == null ? availabilityRepo.findTenantWide(tenantId) : availabilityRepo.findStaffOnly(tenantId, staffId);
        return rows.stream().map(a -> new AvailabilityResponse(a.getId(), a.getStaffId(), a.getDayOfWeek(), a.getStartTime(), a.getEndTime())).toList();
    }

    @Transactional
    public void deleteAvailability(TenantId tenantId, UUID id) {
        BookingAvailability a = availabilityRepo.findById(id)
                .filter(x -> tenantId.getValue().equals(x.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("BookingAvailability", id.toString()));
        availabilityRepo.delete(a);
    }

    @Transactional
    public void addBlock(TenantId tenantId, AddBlockRequest req) {
        String problem = SchedulingRules.blockProblem(req.startTime(), req.endTime());
        if (problem != null) throw bad(problem);
        if (req.staffId() != null) requireStaff(tenantId, req.staffId());
        BookingBlock b = BookingBlock.create(tenantId, req.staffId(),
                req.blockDate(), req.startTime(), req.endTime(), req.reason());
        blockRepo.save(b);
    }

    @Transactional(readOnly = true)
    public List<BlockResponse> getBlocks(TenantId tenantId, LocalDate from, LocalDate to) {
        LocalDate f = from != null ? from : clock.now().toLocalDate();
        LocalDate t = to != null ? to : f.plusDays(90);
        if (t.isBefore(f) || f.plusDays(366).isBefore(t)) throw new HandyFlowException("Ask for at most a year at a time", HttpStatus.BAD_REQUEST, "BAD_DATE_RANGE");
        return blockRepo.findInRange(tenantId, f, t).stream()
                .map(b -> new BlockResponse(b.getId(), b.getStaffId(), b.getBlockDate(), b.getStartTime(), b.getEndTime(), b.getReason())).toList();
    }

    @Transactional
    public void deleteBlock(TenantId tenantId, UUID id) {
        BookingBlock b = blockRepo.findById(id)
                .filter(x -> tenantId.getValue().equals(x.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("BookingBlock", id.toString()));
        blockRepo.delete(b);
    }

    // ── Available slots ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AvailableSlot> getAvailableSlots(TenantId tenantId, UUID serviceId,
                                                 LocalDate date, UUID staffId) {
        BookingService service = serviceRepo.findActiveById(tenantId, serviceId)
                .orElseThrow(() -> new ResourceNotFoundException("BookingService",
                        serviceId.toString()));
        LocalDateTime now = clock.now();
        if (date.isBefore(now.toLocalDate())) return List.of();  // past dates are never bookable

        List<UUID> resources;
        if (staffId != null) {
            requireStaff(tenantId, staffId);
            if (!doesService(serviceId, staffId)) return List.of();
            resources = List.of(staffId);
        } else {
            resources = resourcesFor(tenantId, serviceId);
        }

        SlotEngine.Svc svc = svc(service);
        java.util.TreeSet<Integer> starts = new java.util.TreeSet<>();
        for (UUID r : resources) starts.addAll(slotEngine.freeStarts(tenantId, r, date, svc, now));

        // A service that needs a room is only offered at times when one of its rooms is free.
        if (roomService.needsRoom(serviceId)) {
            List<UUID> rooms = roomService.eligibleRooms(tenantId, serviceId);
            Map<UUID, List<SchedulingRules.Span>> busyRooms = roomService.busyByRoom(tenantId, rooms, date, null);
            starts.removeIf(st -> !RoomRules.anyFree(busyRooms,
                    SchedulingRules.occupied(st, svc.duration(), svc.bufferBefore(), svc.bufferAfter())));
        }

        List<AvailableSlot> out = new ArrayList<>();
        for (int st : starts) {
            LocalTime from = SchedulingRules.timeOf(st);
            LocalTime to = SchedulingRules.timeOf(st + svc.duration());
            out.add(new AvailableSlot(from, to, from + " – " + to));
        }
        return out;
    }

    // ── Bookings ──────────────────────────────────────────────────────────────

    /**
     * List bookings with optional filters.
     *
     * WHY JdbcTemplate with a JOIN instead of JPA?
     * The original used JPA for the list query but then called serviceRepo
     * and staffRepo inside the RowMapper — once per row.  50 bookings = 100
     * extra queries.  This is the classic N+1 problem.
     *
     * The fix: JOIN booking_services and booking_staff directly in SQL so
     * names are resolved in one query.  JdbcTemplate is the right tool here
     * because we need a dynamic WHERE clause (status/date/staffId filters)
     * which is awkward to compose in JPQL.
     */
    @Transactional(readOnly = true)
    public Page<BookingResponse> getBookings(TenantId tenantId, String status,
                                             LocalDate date, LocalDate dateFrom,
                                             LocalDate dateTo, UUID staffId,
                                             String search, Pageable pageable) {
        // JOIN resolves service name + staff name in a single query — no N+1
        String baseSelect = """
                SELECT b.*,
                       bs.name  AS service_name,
                       bst.name AS staff_name,
                       br.name  AS room_name
                FROM bookings b
                LEFT JOIN booking_services bs  ON bs.id  = b.service_id AND bs.tenant_id = b.tenant_id
                LEFT JOIN booking_staff    bst ON bst.id = b.staff_id   AND bst.tenant_id = b.tenant_id
                LEFT JOIN booking_rooms    br  ON br.id  = b.room_id    AND br.tenant_id  = b.tenant_id
                WHERE b.tenant_id = ?
                """;

        List<Object> params = new ArrayList<>();
        params.add(tenantId.getValue());

        StringBuilder where = new StringBuilder();
        if (status != null && !status.isBlank()) {
            where.append(" AND b.status = ?");
            params.add(status);
        }
        // Exact date filter (single day — BookingsTab date picker)
        if (date != null) {
            where.append(" AND b.booking_date = ?");
            params.add(date);
        }
        // Date range filter (calendar week view — dateFrom+dateTo, mutually exclusive with date)
        // WHY two separate params instead of one interval?
        // The frontend sends the Monday and Sunday of the visible week.
        // BETWEEN is inclusive on both ends, which is correct: a booking on
        // Sunday must appear in the Sunday column of the calendar.
        if (date == null && dateFrom != null) {
            where.append(" AND b.booking_date >= ?");
            params.add(dateFrom);
        }
        if (date == null && dateTo != null) {
            where.append(" AND b.booking_date <= ?");
            params.add(dateTo);
        }
        if (staffId != null) {
            where.append(" AND b.staff_id = ?");
            params.add(staffId);
        }
        if (search != null && !search.isBlank()) {
            // WHY ILIKE? Case-insensitive — works without pg_trgm.
            // Covers partial name ("Tha" matches "Thabo") and
            // phone prefix ("+27 82" matches any +27 82 number).
            where.append(" AND (b.client_name ILIKE ? OR b.client_phone ILIKE ? OR b.client_email ILIKE ?)");
            String term = "%" + search.strip() + "%";
            params.add(term); params.add(term); params.add(term);
        }

        String countSql = "SELECT COUNT(*) FROM bookings b WHERE b.tenant_id = ?"
                + where;
        String pageSql  = baseSelect + where
                + " ORDER BY b.booking_date DESC, b.start_time ASC LIMIT ? OFFSET ?";

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageable.getPageSize());
        pageParams.add(pageable.getOffset());

        List<BookingResponse> rows = jdbc.query(pageSql,
                (rs, n) -> mapBookingResponse(rs),
                pageParams.toArray());

        Long total = jdbc.queryForObject(countSql, Long.class, params.toArray());
        return new PageImpl<>(rows, pageable, total != null ? total : 0L);
    }

    @Transactional(readOnly = true)
    public BookingResponse getBooking(TenantId tenantId, UUID id) {
        // Single-row fetch: JOIN is worth it even here for consistency
        List<BookingResponse> rows = jdbc.query("""
                SELECT b.*,
                       bs.name  AS service_name,
                       bst.name AS staff_name,
                       br.name  AS room_name
                FROM bookings b
                LEFT JOIN booking_services bs  ON bs.id  = b.service_id AND bs.tenant_id = b.tenant_id
                LEFT JOIN booking_staff    bst ON bst.id = b.staff_id   AND bst.tenant_id = b.tenant_id
                LEFT JOIN booking_rooms    br  ON br.id  = b.room_id    AND br.tenant_id  = b.tenant_id
                WHERE b.tenant_id = ? AND b.id = ?
                """,
                (rs, n) -> mapBookingResponse(rs),
                tenantId.getValue(), id);

        if (rows.isEmpty())
            throw new ResourceNotFoundException("Booking", id.toString());
        return rows.get(0);
    }

    @Transactional
    public BookingResponse createBooking(TenantId tenantId, CreateBookingRequest req) {
        BookingService service = serviceRepo.findActiveById(tenantId, req.serviceId())
                .orElseThrow(() -> new ResourceNotFoundException("BookingService",
                        req.serviceId().toString()));

        LocalDateTime now = clock.now();
        SlotEngine.Svc svc = svc(service);
        int startMinutes = SchedulingRules.minutes(req.startTime());

        // One set of rules (hours, blocks, other bookings with their buffers, lead time, advance limit, midnight) decides here,
        // the same ones that build the free-times list. The person's row is locked first so two requests are checked one after the other.
        UUID chosen = chooseResource(tenantId, req.serviceId(), req.staffId(), req.bookingDate(), startMinutes, svc, now, null);
        UUID room = chooseRoom(tenantId, req.serviceId(), req.bookingDate(), startMinutes, svc, null, null);

        // A blocked customer cannot book (staff or online).
        za.co.handyflow.platform.crm.CustomerGate.requireNotBlocked(crmFacade, tenantId, req.customerId());

        // ── Create the booking ────────────────────────────────────────────────
        String number = numberGen.next(tenantId);
        Booking booking = Booking.create(tenantId, number, req.serviceId(),
                chosen, req.customerId(), req.clientName(), req.clientEmail(),
                req.clientPhone(), req.bookingDate(), req.startTime(),
                service.getDurationMinutes(), service.getBufferBeforeMinutes(), service.getBufferAfterMinutes(),
                service.getPrice(), req.notes());
        booking.assignRoom(room);

        try {
            bookingRepo.saveAndFlush(booking);
        } catch (DataIntegrityViolationException ex) {
            // DB unique index fired — concurrent booking beat us to this slot
            // Convert the constraint violation to a friendly 409
            throw new ConflictException(
                    "This time slot was just taken. Please select another slot.");
        }

        log.info("Created booking={} client={} date={} service={}",
                number, req.clientName(), req.bookingDate(), service.getName());

        if (req.customerId() != null) {
            // On the customer's timeline. A timeline failure must not fail the booking.
            try {
                crmFacade.notifyBookingLinked(tenantId, req.customerId(), booking.getId(), null);
            } catch (RuntimeException e) {
                log.warn("Could not record booking={} on the customer timeline: {}", number, e.getMessage());
            }
        }

        // Tell the customer, in the business's name. Failure to send never undoes the booking.
        mailer.send(tenantId, booking, BookingEmailText.Kind.RECEIVED, service.getName(), staffNameOf(tenantId, booking.getStaffId()), null, null, null);

        return getBooking(tenantId, booking.getId());
    }

    /**
     * A booking made by a customer on the public page. Same rules as a front-desk booking (hours, blocks, buffers, lead time, row lock,
     * database constraint). It is stamped ONLINE with the customer's private manage key and the time they agreed to the privacy wording.
     * With {@code autoConfirm} it is confirmed at once and the customer gets one email (confirmed, with the PDF); otherwise one "received" email.
     */
    @Transactional
    public Booking createOnline(TenantId tenantId, CreateBookingRequest req, boolean autoConfirm, String manageToken, UUID customerId) {
        BookingService service = serviceRepo.findActiveById(tenantId, req.serviceId())
                .orElseThrow(() -> new ResourceNotFoundException("BookingService", req.serviceId().toString()));
        LocalDateTime now = clock.now();
        SlotEngine.Svc svc = svc(service);
        UUID chosen = chooseResource(tenantId, req.serviceId(), req.staffId(), req.bookingDate(), SchedulingRules.minutes(req.startTime()), svc, now, null);
        UUID room = chooseRoom(tenantId, req.serviceId(), req.bookingDate(), SchedulingRules.minutes(req.startTime()), svc, null, null);

        String number = numberGen.next(tenantId);
        Booking booking = Booking.create(tenantId, number, req.serviceId(), chosen, customerId, req.clientName(), req.clientEmail(), req.clientPhone(),
                req.bookingDate(), req.startTime(), service.getDurationMinutes(), service.getBufferBeforeMinutes(), service.getBufferAfterMinutes(),
                service.getPrice(), req.notes());
        booking.assignRoom(room);
        booking.markOnline(manageToken, java.time.Instant.now());
        if (autoConfirm) booking.confirm();
        try {
            bookingRepo.saveAndFlush(booking);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("This time was just taken. Please choose another time.");
        }
        log.info("Created ONLINE booking={} date={} service={} confirmed={}", number, req.bookingDate(), service.getName(), autoConfirm);

        String staffName = staffNameOf(tenantId, booking.getStaffId());
        if (autoConfirm) {
            byte[] pdf = null;
            try { pdf = confirmationPdfService.generate(tenantId, booking); }
            catch (Exception ex) { log.warn("[Bookings] PDF generation failed for booking={}: {}", number, ex.getMessage()); }
            mailer.send(tenantId, booking, BookingEmailText.Kind.CONFIRMED, service.getName(), staffName, null, null, pdf);
        } else {
            mailer.send(tenantId, booking, BookingEmailText.Kind.RECEIVED, service.getName(), staffName, null, null, null);
        }
        return booking;
    }

    /**
     * Reschedule an existing booking to a new date and time.
     *
     * WHY not cancel + recreate?
     * Cancelling and recreating:
     *   - Changes the booking number (confuses clients who have BK-2026-00043)
     *   - Loses the "created at" timestamp (reporting shows a gap)
     *   - Can't distinguish a reschedule from a cancel+new in analytics
     *
     * The reschedule endpoint keeps the same booking record, stores the
     * original date/time for audit, and updates to the new slot.
     */
    /** Corrects the client's details and notes while the booking is still in play. */
    @Transactional
    public BookingResponse updateDetails(TenantId tenantId, UUID id, UpdateBookingDetailsRequest req) {
        Booking booking = findByTenant(tenantId, id);
        var refusal = BookingDetailsRules.check(booking.getStatus(), req.clientName(), req.clientEmail());
        if (refusal.isPresent()) throw new ConflictException(refusal.get().message());
        booking.editDetails(BookingDetailsRules.clean(req.clientName(), req.clientEmail(), req.clientPhone(), req.notes()));
        bookingRepo.saveAndFlush(booking);
        return getBooking(tenantId, id);
    }

    @Transactional
    public BookingResponse rescheduleBooking(TenantId tenantId, UUID id,
                                             RescheduleBookingRequest req) {
        Booking booking = findByTenant(tenantId, id);

        if (!List.of("PENDING", "CONFIRMED").contains(booking.getStatus())) {
            throw new ConflictException(
                    "Only PENDING or CONFIRMED bookings can be rescheduled. "
                            + "Current status: " + booking.getStatus());
        }

        // The service may have been removed since; the booking keeps its length and buffers.
        BookingService service = serviceRepo.findById(booking.getServiceId())
                .filter(x -> tenantId.getValue().equals(x.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("BookingService", booking.getServiceId().toString()));

        LocalTime newEnd = req.newStartTime().plusMinutes(booking.getDurationMinutes());
        SlotEngine.Svc svc = new SlotEngine.Svc(booking.getDurationMinutes(), booking.getBufferBeforeMinutes(), booking.getBufferAfterMinutes(),
                service.getMinLeadTimeMinutes(), service.getMaxAdvanceDays());
        // Same rules as a new booking; this booking's own old slot does not count against the new one.
        chooseResource(tenantId, booking.getServiceId(), booking.getStaffId() == null ? NO_STAFF_FIXED : booking.getStaffId(), req.newDate(),
                SchedulingRules.minutes(req.newStartTime()), svc, clock.now(), id);
        // Keeps its room when that room is free at the new time, otherwise takes another free one.
        UUID newRoom = chooseRoom(tenantId, booking.getServiceId(), req.newDate(), SchedulingRules.minutes(req.newStartTime()), svc, id, booking.getRoomId());

        String movedFrom = BookingMailer.was(booking.getBookingDate(), booking.getStartTime(), booking.getEndTime());
        booking.reschedule(req.newDate(), req.newStartTime(), newEnd, req.reason());
        booking.assignRoom(newRoom);
        try {
            bookingRepo.saveAndFlush(booking);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("The new time slot was just taken. Please choose another.");
        }

        mailer.send(tenantId, booking, BookingEmailText.Kind.RESCHEDULED, service.getName(), staffNameOf(tenantId, booking.getStaffId()), null, movedFrom, null);
        log.info("Rescheduled booking={} from {}/{} to {}/{}",
                booking.getBookingNumber(),
                booking.getOriginalBookingDate(), booking.getOriginalStartTime(),
                req.newDate(), req.newStartTime());

        return getBooking(tenantId, id);
    }

    @Transactional
    public BookingResponse confirmBooking(TenantId tenantId, UUID id) {
        Booking b = findByTenant(tenantId, id);
        b.confirm();
        bookingRepo.save(b);
        log.info("Confirmed booking={}", b.getBookingNumber());

        // Email the customer: their appointment is locked in. The PDF is a bonus; if it cannot be made the email still goes.
        if (b.getClientEmail() != null && !b.getClientEmail().isBlank()) {
            String serviceName = serviceNameOf(b.getServiceId());
            byte[] pdf = null;
            try { pdf = confirmationPdfService.generate(tenantId, b); }
            catch (Exception ex) { log.warn("[Bookings] PDF generation failed for booking={} — sending without attachment: {}", b.getBookingNumber(), ex.getMessage()); }
            mailer.send(tenantId, b, BookingEmailText.Kind.CONFIRMED, serviceName, staffNameOf(tenantId, b.getStaffId()), null, null, pdf);
        }
        return getBooking(tenantId, id);
    }

    @Transactional
    public BookingResponse startBooking(TenantId tenantId, UUID id) {
        Booking b = findByTenant(tenantId, id);
        b.start();
        bookingRepo.save(b);
        return getBooking(tenantId, id);
    }

    @Transactional
    public BookingResponse completeBooking(TenantId tenantId, UUID id) {
        Booking b = findByTenant(tenantId, id);
        b.complete();
        bookingRepo.save(b);
        log.info("Completed booking={}", b.getBookingNumber());
        return getBooking(tenantId, id);
    }

    @Transactional
    public BookingResponse cancelBooking(TenantId tenantId, UUID id, String reason) {
        Booking b = findByTenant(tenantId, id);
        b.cancel(reason);
        bookingRepo.save(b);
        log.info("Cancelled booking={} reason={}", b.getBookingNumber(), reason);

        // Email the customer, with a calendar file that removes the entry.
        mailer.send(tenantId, b, BookingEmailText.Kind.CANCELLED, serviceNameOf(b.getServiceId()), staffNameOf(tenantId, b.getStaffId()), reason, null, null);
        return getBooking(tenantId, id);
    }

    // ── Skill mapping (staff–service assignments) ────────────────────────────────

    /**
     * Assign a list of staff members to a service (replaces existing assignments).
     * WHY replace rather than add? It avoids stale assignments — if a staff member
     * leaves and is removed from the list, the old assignment is gone.
     * The UI sends the full current selection every time.
     */
    @Transactional
    public void setServiceStaff(TenantId tenantId, UUID serviceId, java.util.List<UUID> staffIds) {
        // Guard: service must belong to this tenant
        serviceRepo.findActiveById(tenantId, serviceId)
                .orElseThrow(() -> new ResourceNotFoundException("BookingService", serviceId.toString()));
        if (staffIds == null) staffIds = java.util.List.of();
        if (staffIds.size() > 200) throw new HandyFlowException("Too many staff in one list", HttpStatus.BAD_REQUEST, "TOO_MANY");
        java.util.List<UUID> distinct = staffIds.stream().distinct().toList();
        distinct.forEach(sid -> requireStaff(tenantId, sid));   // every id must be a staff member of this business
        // Replace all existing assignments
        serviceStaffRepo.deleteByServiceId(serviceId);
        distinct.forEach(staffId ->
                serviceStaffRepo.save(BookingServiceStaff.of(serviceId, staffId)));
        log.info("[Bookings] Set service={} staff assignments={} tenant={}", serviceId, staffIds.size(), tenantId);
    }

    @Transactional(readOnly = true)
    public java.util.List<UUID> getServiceStaff(TenantId tenantId, UUID serviceId) {
        serviceRepo.findActiveById(tenantId, serviceId)
                .orElseThrow(() -> new ResourceNotFoundException("BookingService", serviceId.toString()));
        return serviceStaffRepo.findStaffIdsByService(serviceId);
    }

    // ── Staff management ──────────────────────────────────────────────────────

    @Transactional
    public StaffResponse updateStaff(TenantId tenantId, UUID id, UpdateStaffRequest req) {
        BookingStaff s = staffRepo.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("BookingStaff", id.toString()));
        s.update(req.name(), req.email(), req.phone());
        if (req.unlinkUser()) s.linkUser(null);
        else if (req.userId() != null) { checkLogin(tenantId, req.userId(), s.getId()); s.linkUser(req.userId()); }
        saveStaff(s);
        log.info("Updated staff={} tenant={}", id, tenantId);
        return toStaffResponse(s);
    }

    @Transactional
    public void deactivateStaff(TenantId tenantId, UUID id) {
        BookingStaff s = staffRepo.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("BookingStaff", id.toString()));
        s.deactivate();
        staffRepo.save(s);
        log.info("Deactivated staff={} tenant={}", id, tenantId);
    }

    // ── Service management ────────────────────────────────────────────────────

    @Transactional
    public void deleteService(TenantId tenantId, UUID id) {
        // WHY soft delete and not hard delete?
        // Bookings reference service_id.  A hard DELETE would violate the
        // FK constraint on the bookings table and destroy historical records
        // (past revenue, analytics).  Soft delete marks the service as inactive
        // and deleted_at is set — it disappears from the active services list
        // but past bookings still resolve correctly.
        BookingService s = serviceRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("BookingService", id.toString()));
        s.softDelete();
        serviceRepo.save(s);
        log.info("Soft-deleted service={} name='{}' tenant={}", id, s.getName(), tenantId);
    }

    @Transactional
    public BookingResponse markNoShow(TenantId tenantId, UUID id) {
        Booking b = findByTenant(tenantId, id);
        b.markNoShow();
        bookingRepo.save(b);
        // Only when the owner has switched the notice on (default off).
        if (noShowNoticeOn(tenantId)) {
            mailer.send(tenantId, b, BookingEmailText.Kind.NO_SHOW, serviceNameOf(b.getServiceId()), staffNameOf(tenantId, b.getStaffId()), null, null, null);
        }
        return getBooking(tenantId, id);
    }

    private boolean noShowNoticeOn(TenantId tenantId) {
        List<Boolean> r = jdbc.query("SELECT notify_no_show FROM booking_email_settings WHERE tenant_id = ?", (rs, i) -> rs.getBoolean(1), tenantId.getValue());
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    public EmailSettings emailSettings(TenantId tenantId) {
        return new EmailSettings(noShowNoticeOn(tenantId));
    }

    @Transactional
    public EmailSettings saveEmailSettings(TenantId tenantId, EmailSettings in) {
        jdbc.update("""
                INSERT INTO booking_email_settings (tenant_id, notify_no_show, updated_at) VALUES (?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET notify_no_show = EXCLUDED.notify_no_show, updated_at = now()
                """, tenantId.getValue(), in.notifyNoShow());
        return new EmailSettings(in.notifyNoShow());
    }

    public record EmailSettings(boolean notifyNoShow) {}

    // ── Email helpers ─────────────────────────────────────────────────────────

    /** The service's name even if it was removed since (the booking keeps pointing at it). */
    private String serviceNameOf(UUID serviceId) {
        return serviceRepo.findById(serviceId).map(BookingService::getName).orElse("Appointment");
    }

    private String staffNameOf(TenantId tenantId, UUID staffId) {
        if (staffId == null) return null;
        return staffRepo.findByTenantAndId(tenantId, staffId).map(BookingStaff::getName).orElse(null);
    }

    // ── Scheduling helpers ────────────────────────────────────────────────────

    /** Marks "this booking has no staff person": distinct from "choose any". */
    private static final UUID NO_STAFF_FIXED = new UUID(0L, 0L);

    private static SlotEngine.Svc svc(BookingService s) {
        return new SlotEngine.Svc(s.getDurationMinutes(), s.getBufferBeforeMinutes(), s.getBufferAfterMinutes(), s.getMinLeadTimeMinutes(), s.getMaxAdvanceDays());
    }

    private static HandyFlowException bad(String code) {
        return new HandyFlowException(SchedulingRules.message(code), HttpStatus.BAD_REQUEST, code);
    }

    /** The staff member must belong to this business. */
    private BookingStaff requireStaff(TenantId tenantId, UUID staffId) {
        return staffRepo.findByTenantAndId(tenantId, staffId)
                .orElseThrow(() -> new ResourceNotFoundException("BookingStaff", staffId.toString()));
    }

    /** Does this person do this service? A service with no assignments is open to everyone. */
    private boolean doesService(UUID serviceId, UUID staffId) {
        return !serviceStaffRepo.hasAnyAssignments(serviceId) || serviceStaffRepo.existsAssignment(serviceId, staffId);
    }

    /**
     * The people who can take this service: active staff who do it. A business with no staff records at all is treated as one
     * person (the list holds a single null). A business with staff but nobody who does this service gets an empty list.
     */
    private List<UUID> resourcesFor(TenantId tenantId, UUID serviceId) {
        List<BookingStaff> active = staffRepo.findAllActive(tenantId);
        if (active.isEmpty()) return java.util.Collections.singletonList(null);
        return active.stream().map(BookingStaff::getId).filter(sid -> doesService(serviceId, sid)).toList();
    }

    /**
     * Checks that the booking fits and returns who it is for. A given staff member is checked as they are. With no staff member given
     * ("any available") the least busy person who is free is picked inside the lock. Throws 409 with the reason when nothing fits.
     * {@code staffId == NO_STAFF_FIXED} means the booking has no staff person (a business without staff records).
     */
    private UUID chooseResource(TenantId tenantId, UUID serviceId, UUID staffId, LocalDate date, int startMinutes,
                                SlotEngine.Svc svc, LocalDateTime now, UUID ignoreBookingId) {
        List<UUID> candidates;
        if (staffId == null) {
            candidates = resourcesFor(tenantId, serviceId);
            if (candidates.isEmpty()) throw new ConflictException("Nobody is set up to do this service.");
        } else if (NO_STAFF_FIXED.equals(staffId)) {
            candidates = java.util.Collections.singletonList(null);
        } else {
            BookingStaff st = requireStaff(tenantId, staffId);
            if (!st.isActive()) throw new ConflictException("This staff member is not active.");
            if (!doesService(serviceId, staffId)) throw new ConflictException("This staff member does not do this service.");
            candidates = List.of(staffId);
        }

        // Lock in a fixed order so two requests can never wait on each other.
        List<UUID> locked = new ArrayList<>(candidates);
        locked.sort(java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder()));
        for (UUID r : locked) lock(tenantId, r);

        UUID best = null; boolean found = false; int bestBusy = Integer.MAX_VALUE;
        java.util.Set<String> problems = new java.util.LinkedHashSet<>();
        for (UUID r : candidates) {
            String problem = slotEngine.problem(tenantId, r, date, startMinutes, svc, now, ignoreBookingId);
            if (problem != null) { problems.add(problem); continue; }
            int busy = slotEngine.dayFor(tenantId, r, date, ignoreBookingId).busy().size();
            if (!found || busy < bestBusy) { best = r; bestBusy = busy; found = true; }
        }
        if (!found) {
            String code = problems.size() == 1 ? problems.iterator().next() : "TAKEN";
            throw new ConflictException(SchedulingRules.message(code));
        }
        return best;
    }

    /**
     * The room for this booking, or null when the service needs none. The rooms are locked (after the person, always in that order) and the
     * same overlap rule as for people is checked, so two requests cannot take the last free room together. Throws 409 when no room is free.
     */
    private UUID chooseRoom(TenantId tenantId, UUID serviceId, LocalDate date, int startMinutes, SlotEngine.Svc svc, UUID ignoreBookingId, UUID preferred) {
        if (!roomService.needsRoom(serviceId)) return null;
        List<UUID> order = roomService.eligibleRooms(tenantId, serviceId);
        if (order.isEmpty()) throw new ConflictException(RoomRules.noRoomSetUpMessage());
        roomService.lock(tenantId, order);
        Map<UUID, List<SchedulingRules.Span>> busy = roomService.busyByRoom(tenantId, order, date, ignoreBookingId);
        UUID room = RoomRules.pick(order, busy, SchedulingRules.occupied(startMinutes, svc.duration(), svc.bufferBefore(), svc.bufferAfter()), preferred);
        if (room == null) throw new ConflictException(RoomRules.noRoomMessage());
        return room;
    }

    private void lock(TenantId tenantId, UUID resourceId) {
        if (resourceId != null) staffRepo.findForUpdate(tenantId, resourceId);
        else jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext(?))", "bookings:" + tenantId.getValue());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Returns the raw Booking entity — used by the PDF controller. */
    @Transactional(readOnly = true)
    public Booking getBookingEntity(TenantId tenantId, UUID id) {
        return findByTenant(tenantId, id);
    }

    private Booking findByTenant(TenantId tenantId, UUID id) {
        return bookingRepo.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Booking", id.toString()));
    }

    /**
     * Maps a JDBC ResultSet row (with joined service_name + staff_name) to BookingResponse.
     * service_name and staff_name come from the JOIN — no extra queries needed.
     */
    private BookingResponse mapBookingResponse(java.sql.ResultSet rs) throws java.sql.SQLException {
        String staffIdStr = rs.getString("staff_id");
        String invIdStr   = rs.getString("invoice_id");

        var confirmedTs   = rs.getTimestamp("confirmed_at");
        var completedTs   = rs.getTimestamp("completed_at");
        var createdTs     = rs.getTimestamp("created_at");
        var rescheduledTs = rs.getTimestamp("rescheduled_at");

        return new BookingResponse(
                UUID.fromString(rs.getString("id")),
                rs.getString("booking_number"),
                UUID.fromString(rs.getString("service_id")),
                rs.getString("service_name"),
                staffIdStr != null ? UUID.fromString(staffIdStr) : null,
                rs.getString("staff_name"),
                rs.getString("client_name"),
                rs.getString("client_email"),
                rs.getString("client_phone"),
                rs.getObject("booking_date", LocalDate.class),
                rs.getObject("start_time",   LocalTime.class),
                rs.getObject("end_time",     LocalTime.class),
                rs.getInt("duration_minutes"),
                rs.getString("status"),
                rs.getBigDecimal("price"),
                rs.getString("notes"),
                invIdStr != null ? UUID.fromString(invIdStr) : null,
                confirmedTs   != null ? confirmedTs.toInstant()   : null,
                completedTs   != null ? completedTs.toInstant()   : null,
                createdTs     != null ? createdTs.toInstant()     : null,
                rs.getString("cancellation_reason"),
                rs.getObject("original_booking_date", LocalDate.class),
                rescheduledTs != null ? rescheduledTs.toInstant() : null,
                rs.getString("customer_id") != null ? UUID.fromString(rs.getString("customer_id")) : null,
                rs.getString("room_id") != null ? UUID.fromString(rs.getString("room_id")) : null,
                rs.getString("room_name")
        );
    }

    // ── Mappers ───────────────────────────────────────────────────────────────

    private ServiceResponse toServiceResponse(BookingService s) {
        return new ServiceResponse(
                s.getId(), s.getName(), s.getDescription(),
                s.getDurationMinutes(), s.getPrice(), s.getCurrency(),
                s.getColor(), s.isActive(),
                s.getBufferBeforeMinutes(), s.getBufferAfterMinutes(),
                s.getMinLeadTimeMinutes(), s.getMaxAdvanceDays(),
                s.getCreatedAt(), s.isBookableOnline());
    }

    private StaffResponse toStaffResponse(BookingStaff s) {
        return new StaffResponse(s.getId(), s.getName(), s.getEmail(),
                s.getPhone(), s.getEmployeeId(), s.isActive(), s.getUserId());
    }

    // ── Staff logins and own-diary access ─────────────────────────────────────

    /** The login must be an active person of this company, and not already linked to another staff member. */
    private void checkLogin(TenantId tenantId, UUID userId, UUID staffId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'", Integer.class, userId, tenantId.getValue());
        if (n == null || n == 0) throw new ResourceNotFoundException("User", userId.toString());
        boolean taken = staffRepo.findByLogin(tenantId, userId).stream().anyMatch(o -> !o.getId().equals(staffId));
        if (taken) throw new ConflictException("That login is already linked to another staff member.");
    }

    private void saveStaff(BookingStaff s) {
        try { staffRepo.saveAndFlush(s); }
        catch (DataIntegrityViolationException ex) { throw new ConflictException("That login is already linked to another staff member."); }
    }

    /** The staff member this login is linked to, for someone limited to their own diary. */
    @Transactional(readOnly = true)
    public UUID staffIdForUser(TenantId tenantId, UUID userId) {
        if (userId == null) throw new za.co.handyflow.platform.shared.HandyFlowException("Not signed in.", org.springframework.http.HttpStatus.FORBIDDEN, "NOT_LINKED_TO_STAFF");
        return staffRepo.findByLogin(tenantId, userId).stream()
                .filter(BookingStaff::isActive)
                .map(BookingStaff::getId).findFirst()
                .orElseThrow(() -> new za.co.handyflow.platform.shared.HandyFlowException(
                        "Your login is not linked to a staff member yet. Ask an administrator to link it in Bookings > Staff.",
                        org.springframework.http.HttpStatus.FORBIDDEN, "NOT_LINKED_TO_STAFF"));
    }

    /** For someone limited to their own diary: this booking must be theirs, otherwise it does not exist as far as they can tell. */
    @Transactional(readOnly = true)
    public void requireVisible(TenantId tenantId, UUID bookingId, UUID ownStaffId) {
        if (ownStaffId == null) return;
        Booking b = findByTenant(tenantId, bookingId);
        if (!AccessScope.canSee(ownStaffId, b.getStaffId())) throw new ResourceNotFoundException("Booking", bookingId.toString());
    }
}
