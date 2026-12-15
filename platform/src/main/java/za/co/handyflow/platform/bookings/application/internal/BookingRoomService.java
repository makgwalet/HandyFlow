package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookings.domain.model.RoomRules;
import za.co.handyflow.platform.bookings.domain.model.SchedulingRules;
import za.co.handyflow.platform.bookings.domain.model.SchedulingRules.Span;
import za.co.handyflow.platform.bookings.dto.RoomDtos.RoomResponse;
import za.co.handyflow.platform.bookings.dto.RoomDtos.SaveRoomRequest;
import za.co.handyflow.platform.shared.ConflictException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

/**
 * Rooms: set-up (add, rename, switch off), which rooms a service needs, and what a room is busy with on a day.
 * A service with no rooms ticked needs no room. Every query carries the business's tenant id.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingRoomService {

    private final JdbcTemplate jdbc;

    // ── Set-up ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<RoomResponse> list(TenantId tenantId) {
        return jdbc.query("SELECT id, name, active FROM booking_rooms WHERE tenant_id = ? ORDER BY active DESC, lower(name)",
                (rs, n) -> new RoomResponse(UUID.fromString(rs.getString("id")), rs.getString("name"), rs.getBoolean("active")),
                tenantId.getValue());
    }

    @Transactional
    public RoomResponse create(TenantId tenantId, SaveRoomRequest req) {
        String problem = RoomRules.nameProblem(req.name());
        if (problem != null) throw new ConflictException(problem);
        String name = RoomRules.clean(req.name());
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO booking_rooms (id, tenant_id, name, active) VALUES (?, ?, ?, true)", id, tenantId.getValue(), name);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("You already have a room called " + name + ".");
        }
        log.info("Added room={} name='{}' tenant={}", id, name, tenantId);
        return new RoomResponse(id, name, true);
    }

    @Transactional
    public RoomResponse update(TenantId tenantId, UUID id, SaveRoomRequest req) {
        RoomResponse current = find(tenantId, id);
        String problem = RoomRules.nameProblem(req.name());
        if (problem != null) throw new ConflictException(problem);
        String name = RoomRules.clean(req.name());
        boolean active = req.active() == null ? current.active() : req.active();
        try {
            jdbc.update("UPDATE booking_rooms SET name = ?, active = ?, updated_at = NOW() WHERE tenant_id = ? AND id = ?",
                    name, active, tenantId.getValue(), id);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("You already have a room called " + name + ".");
        }
        return new RoomResponse(id, name, active);
    }

    private RoomResponse find(TenantId tenantId, UUID id) {
        List<RoomResponse> rows = jdbc.query("SELECT id, name, active FROM booking_rooms WHERE tenant_id = ? AND id = ?",
                (rs, n) -> new RoomResponse(UUID.fromString(rs.getString("id")), rs.getString("name"), rs.getBoolean("active")),
                tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("BookingRoom", id.toString());
        return rows.get(0);
    }

    // ── Which rooms a service needs ──────────────────────────────────────────

    /** The rooms ticked for this service (active or not). The service must belong to this business. */
    @Transactional(readOnly = true)
    public List<UUID> serviceRooms(TenantId tenantId, UUID serviceId) {
        requireService(tenantId, serviceId);
        return jdbc.query("SELECT room_id FROM booking_service_rooms WHERE service_id = ?",
                (rs, n) -> UUID.fromString(rs.getString("room_id")), serviceId);
    }

    @Transactional
    public void setServiceRooms(TenantId tenantId, UUID serviceId, List<UUID> roomIds) {
        requireService(tenantId, serviceId);
        Set<UUID> wanted = new LinkedHashSet<>(roomIds == null ? List.<UUID>of() : roomIds);
        if (wanted.size() > RoomRules.MAX_ROOMS_PER_SERVICE) throw new ConflictException("Too many rooms for one service.");
        for (UUID room : wanted) find(tenantId, room);      // every room must be this business's
        jdbc.update("DELETE FROM booking_service_rooms WHERE service_id = ?", serviceId);
        for (UUID room : wanted) jdbc.update("INSERT INTO booking_service_rooms (service_id, room_id) VALUES (?, ?)", serviceId, room);
        log.info("Service={} now uses {} room(s) tenant={}", serviceId, wanted.size(), tenantId);
    }

    private void requireService(TenantId tenantId, UUID serviceId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM booking_services WHERE tenant_id = ? AND id = ?", Integer.class, tenantId.getValue(), serviceId);
        if (n == null || n == 0) throw new ResourceNotFoundException("BookingService", serviceId.toString());
    }

    // ── Used when booking ────────────────────────────────────────────────────

    /** Does this service need a room at all (any room ticked)? */
    @Transactional(readOnly = true)
    public boolean needsRoom(UUID serviceId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM booking_service_rooms WHERE service_id = ?", Integer.class, serviceId);
        return n != null && n > 0;
    }

    /** The active rooms this service can use, in name order (a steady order for the pick). */
    @Transactional(readOnly = true)
    public List<UUID> eligibleRooms(TenantId tenantId, UUID serviceId) {
        return jdbc.query("""
                        SELECT r.id FROM booking_rooms r
                        JOIN booking_service_rooms sr ON sr.room_id = r.id
                        WHERE sr.service_id = ? AND r.tenant_id = ? AND r.active = true
                        ORDER BY lower(r.name), r.id
                        """,
                (rs, n) -> UUID.fromString(rs.getString("id")), serviceId, tenantId.getValue());
    }

    /** Locks the rooms in a fixed order, so two requests for the same room are checked one after the other and cannot wait on each other. */
    public void lock(TenantId tenantId, List<UUID> roomIds) {
        List<UUID> sorted = new ArrayList<>(roomIds);
        Collections.sort(sorted);
        for (UUID id : sorted) jdbc.queryForList("SELECT id FROM booking_rooms WHERE tenant_id = ? AND id = ? FOR UPDATE", tenantId.getValue(), id);
    }

    /** What each room is busy with on a day: the buffered span of every live booking in it. {@code ignoreBookingId} is the booking being moved. */
    @Transactional(readOnly = true)
    public Map<UUID, List<Span>> busyByRoom(TenantId tenantId, List<UUID> roomIds, LocalDate date, UUID ignoreBookingId) {
        Map<UUID, List<Span>> out = new LinkedHashMap<>();
        for (UUID id : roomIds) out.put(id, new ArrayList<>());
        if (roomIds.isEmpty()) return out;
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        args.add(java.sql.Date.valueOf(date));
        args.addAll(roomIds);
        jdbc.query("""
                        SELECT id, room_id, start_time, duration_minutes, buffer_before_minutes, buffer_after_minutes
                        FROM bookings
                        WHERE tenant_id = ? AND booking_date = ? AND room_id IN (%s)
                          AND status NOT IN ('CANCELLED', 'NO_SHOW')
                        """.formatted(String.join(",", Collections.nCopies(roomIds.size(), "?"))),
                rs -> {
                    UUID bookingId = UUID.fromString(rs.getString("id"));
                    if (ignoreBookingId != null && ignoreBookingId.equals(bookingId)) return;
                    UUID room = UUID.fromString(rs.getString("room_id"));
                    LocalTime start = rs.getObject("start_time", LocalTime.class);
                    out.get(room).add(SchedulingRules.occupied(SchedulingRules.minutes(start), rs.getInt("duration_minutes"),
                            rs.getInt("buffer_before_minutes"), rs.getInt("buffer_after_minutes")));
                },
                args.toArray());
        return out;
    }
}
