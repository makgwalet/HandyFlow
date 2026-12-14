package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookingagency.domain.model.*;
import za.co.handyflow.platform.bookingagency.domain.model.SchedulingRules.Day;
import za.co.handyflow.platform.bookingagency.domain.model.SchedulingRules.Span;
import za.co.handyflow.platform.bookingagency.domain.repository.*;
import za.co.handyflow.platform.bookingagency.dto.ScheduleDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.*;

/**
 * Opening hours, closures and free slots for the booking agency diary. The rules themselves are in {@link SchedulingRules}; this class
 * reads the hours, closures and bookings they need and turns a broken rule into a clear message.
 */
@Service
@RequiredArgsConstructor
public class BookingAgencyScheduleService {

    private static final int SLOT_STEP_MINUTES = 15;
    private static final int MAX_CLOSURE_DAYS = 366;

    private final JdbcTemplate jdbc;
    private final BookAgencyClientRepository clientRepo;
    private final BookAgencyResourceRepository resourceRepo;
    private final BookAgencyOfferingRepository offeringRepo;
    private final BookAgencyBookingRepository bookingRepo;

    // ── Hours ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public WeeklyHoursResponse getWeeklyHours(TenantId tenantId, UUID resourceId) {
        BookAgencyResource r = resource(tenantId, resourceId);
        List<DayHours> days = hoursRows(r.getId());
        return new WeeklyHoursResponse(r.getId(), !days.isEmpty(), days);
    }

    @Transactional
    public WeeklyHoursResponse setWeeklyHours(TenantId tenantId, UUID resourceId, SetWeeklyHoursRequest req) {
        BookAgencyResource r = resource(tenantId, resourceId);
        Set<Integer> seen = new HashSet<>();
        for (DayHours d : req.days()) {
            if (!seen.add(d.weekday())) throw bad("Day " + d.weekday() + " is listed twice", "DUPLICATE_DAY");
            if (!d.openTime().isBefore(d.closeTime())) throw bad("Opening time must be before closing time", "BAD_HOURS");
            boolean hasBreak = d.breakStart() != null || d.breakEnd() != null;
            if (hasBreak && (d.breakStart() == null || d.breakEnd() == null || !d.breakStart().isBefore(d.breakEnd())
                    || d.breakStart().isBefore(d.openTime()) || d.breakEnd().isAfter(d.closeTime()))) {
                throw bad("The break must start before it ends and sit inside the opening hours", "BAD_BREAK");
            }
        }
        jdbc.update("DELETE FROM booka_resource_hours WHERE resource_id = ?", r.getId());
        for (DayHours d : req.days()) {
            jdbc.update("INSERT INTO booka_resource_hours (id, tenant_id, resource_id, weekday, open_time, close_time, break_start, break_end) VALUES (?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), tenantId.getValue(), r.getId(), d.weekday(), Time.valueOf(d.openTime()), Time.valueOf(d.closeTime()),
                    d.breakStart() == null ? null : Time.valueOf(d.breakStart()), d.breakEnd() == null ? null : Time.valueOf(d.breakEnd()));
        }
        return getWeeklyHours(tenantId, resourceId);
    }

    private List<DayHours> hoursRows(UUID resourceId) {
        return jdbc.query("SELECT weekday, open_time, close_time, break_start, break_end FROM booka_resource_hours WHERE resource_id = ? ORDER BY weekday",
                (rs, i) -> new DayHours(rs.getInt("weekday"), rs.getTime("open_time").toLocalTime(), rs.getTime("close_time").toLocalTime(),
                        rs.getTime("break_start") == null ? null : rs.getTime("break_start").toLocalTime(),
                        rs.getTime("break_end") == null ? null : rs.getTime("break_end").toLocalTime()), resourceId);
    }

    /** The working day of a resource on a date, or null when it does not work that day. */
    Day dayFor(BookAgencyResource r, LocalDate date) {
        List<DayHours> rows = hoursRows(r.getId());
        if (rows.isEmpty()) {
            return r.getWorkingHoursStart() == null || r.getWorkingHoursEnd() == null ? null
                    : new Day(r.getWorkingHoursStart(), r.getWorkingHoursEnd(), null, null);
        }
        return rows.stream().filter(d -> d.weekday() == date.getDayOfWeek().getValue()).findFirst()
                .map(d -> new Day(d.openTime(), d.closeTime(), d.breakStart(), d.breakEnd())).orElse(null);
    }

    // ── Closures ─────────────────────────────────────────────────────────────

    @Transactional
    public ClosureResponse addClosure(TenantId tenantId, UUID clientId, CreateClosureRequest req, UUID by) {
        activeClient(tenantId, clientId);
        if (req.dateTo().isBefore(req.dateFrom())) throw bad("The last day must not be before the first day", "BAD_DATES");
        if (req.dateFrom().plusDays(MAX_CLOSURE_DAYS).isBefore(req.dateTo())) throw bad("A closure can be at most a year long", "CLOSURE_TOO_LONG");
        String resourceName = null;
        if (req.resourceId() != null) {
            BookAgencyResource r = resource(tenantId, req.resourceId());
            if (!clientId.equals(r.getClientId())) throw bad("This resource belongs to a different client", "RESOURCE_WRONG_CLIENT");
            resourceName = r.getName();
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO booka_closures (id, tenant_id, client_id, resource_id, date_from, date_to, reason, created_by) VALUES (?,?,?,?,?,?,?,?)",
                id, tenantId.getValue(), clientId, req.resourceId(), req.dateFrom(), req.dateTo(),
                req.reason() == null || req.reason().isBlank() ? null : req.reason().trim(), by);
        return new ClosureResponse(id, clientId, req.resourceId(), resourceName, req.dateFrom(), req.dateTo(), req.reason());
    }

    @Transactional(readOnly = true)
    public List<ClosureResponse> closures(TenantId tenantId, UUID clientId, LocalDate from) {
        activeClient(tenantId, clientId);
        return jdbc.query("""
                SELECT c.id, c.resource_id, r.name AS resource_name, c.date_from, c.date_to, c.reason FROM booka_closures c
                LEFT JOIN booka_resources r ON r.id = c.resource_id
                WHERE c.tenant_id = ? AND c.client_id = ? AND c.date_to >= ? ORDER BY c.date_from
                """, (rs, i) -> new ClosureResponse(rs.getObject("id", UUID.class), clientId, rs.getObject("resource_id", UUID.class),
                        rs.getString("resource_name"), rs.getDate("date_from").toLocalDate(), rs.getDate("date_to").toLocalDate(), rs.getString("reason")),
                tenantId.getValue(), clientId, from == null ? LocalDate.now().minusDays(1) : from);
    }

    @Transactional
    public void deleteClosure(TenantId tenantId, UUID clientId, UUID closureId) {
        activeClient(tenantId, clientId);
        int n = jdbc.update("DELETE FROM booka_closures WHERE id = ? AND tenant_id = ? AND client_id = ?", closureId, tenantId.getValue(), clientId);
        if (n == 0) throw new ResourceNotFoundException("Closure", closureId.toString());
    }

    /** Reason text of a closure covering the date for this client or this resource (empty text when it has no reason), or null when open. */
    String closureFor(UUID clientId, UUID resourceId, LocalDate date) {
        List<String> r = jdbc.query("""
                SELECT COALESCE(reason, '') FROM booka_closures
                WHERE client_id = ? AND date_from <= ? AND date_to >= ? AND (resource_id IS NULL OR resource_id = ?) LIMIT 1
                """, (rs, i) -> rs.getString(1), clientId, date, date, resourceId);
        return r.isEmpty() ? null : r.get(0);
    }

    // ── Checks and free slots ────────────────────────────────────────────────

    /** The client's own current wall-clock time (bookings are kept in the client's time zone). */
    public LocalDateTime clientNow(BookAgencyClient client) {
        ZoneId zone;
        try { zone = ZoneId.of(client.getTimezone()); } catch (Exception e) { zone = ZoneId.of("Africa/Johannesburg"); }
        return LocalDateTime.now(zone);
    }

    /** Throws a clear error when the booking breaks the diary rules (hours, break, closure, past). Overlap is checked separately. */
    public void requireBookable(BookAgencyClient client, BookAgencyResource resource, LocalDateTime start, LocalDateTime end) {
        String closure = closureFor(client.getId(), resource.getId(), start.toLocalDate());
        String code = SchedulingRules.problem(dayFor(resource, start.toLocalDate()), closure, start, end, clientNow(client));
        if (code != null) {
            throw new HandyFlowException(SchedulingRules.explain(code, closure), HttpStatus.UNPROCESSABLE_ENTITY, code);
        }
    }

    /** True when another confirmed booking of this resource blocks the time (the booking being moved is left out). */
    public boolean clashes(UUID resourceId, LocalDateTime start, LocalDateTime blockedUntil, UUID ignoreBookingId) {
        return bookingRepo.findConfirmedCandidatesForOverlapCheck(resourceId, start.minusHours(12), blockedUntil).stream()
                .filter(b -> !b.getId().equals(ignoreBookingId))
                .anyMatch(b -> b.overlaps(start, blockedUntil));
    }

    @Transactional(readOnly = true)
    public AvailabilityResponse availability(TenantId tenantId, UUID clientId, UUID offeringId, LocalDate date, UUID onlyResourceId) {
        return availability(tenantId, clientId, offeringId, date, onlyResourceId, null);
    }

    /** As above, but a booking being moved does not block its own time: {@code ignoreBookingId} is left out of the busy times. */
    public AvailabilityResponse availability(TenantId tenantId, UUID clientId, UUID offeringId, LocalDate date, UUID onlyResourceId, UUID ignoreBookingId) {
        BookAgencyClient client = activeClient(tenantId, clientId);
        BookAgencyOffering offering = offeringRepo.findByTenantAndId(tenantId.getValue(), offeringId)
                .orElseThrow(() -> new ResourceNotFoundException("Offering", offeringId.toString()));
        if (!clientId.equals(offering.getClientId())) throw bad("This offering belongs to a different client", "OFFERING_WRONG_CLIENT");
        List<BookAgencyResource> resources = onlyResourceId != null
                ? List.of(resource(tenantId, onlyResourceId))
                : resourceRepo.findActiveByClient(clientId);
        LocalDateTime now = clientNow(client);
        List<FreeSlots> out = new ArrayList<>();
        for (BookAgencyResource r : resources) {
            if (!clientId.equals(r.getClientId()) || !r.isActive()) continue;
            List<Span> busy = bookingRepo.findConfirmedCandidatesForOverlapCheck(r.getId(), date.atStartOfDay().minusHours(12), date.plusDays(1).atStartOfDay())
                    .stream().filter(b -> !b.getId().equals(ignoreBookingId)).map(b -> new Span(b.getStartDatetime(), b.blockedUntil())).toList();
            List<LocalTime> starts = SchedulingRules.freeStarts(dayFor(r, date), closureFor(clientId, r.getId(), date), date,
                    offering.getDurationMinutes(), offering.getBufferMinutes(), busy, now, SLOT_STEP_MINUTES);
            out.add(new FreeSlots(r.getId(), r.getName(), starts));
        }
        return new AvailabilityResponse(clientId, offeringId, date, offering.getDurationMinutes(), offering.getBufferMinutes(), out);
    }

    // ── Lookups ──────────────────────────────────────────────────────────────

    private BookAgencyClient activeClient(TenantId tenantId, UUID id) {
        return clientRepo.findActiveById(tenantId.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("Client", id.toString()));
    }

    private BookAgencyResource resource(TenantId tenantId, UUID id) {
        return resourceRepo.findByTenantAndId(tenantId.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("Resource", id.toString()));
    }

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }
}
